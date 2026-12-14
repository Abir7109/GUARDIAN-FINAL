from __future__ import annotations

from contextvars import ContextVar, Token
from dataclasses import dataclass
from ipaddress import ip_address
from typing import Any, Optional

from starlette.requests import Request


@dataclass(frozen=True)
class RequestAuditContext:
    ip: Optional[str]
    ip_source: Optional[str]
    peer_ip: Optional[str]
    forwarded_for: Optional[str]
    user_agent: Optional[str]
    method: str
    path: str

    def as_details(self) -> dict[str, Any]:
        values = {
            "ip": self.ip,
            "ip_source": self.ip_source,
            "peer_ip": self.peer_ip,
            "forwarded_for": self.forwarded_for,
            "user_agent": self.user_agent,
            "method": self.method,
            "path": self.path,
        }
        return {key: value for key, value in values.items() if value}


_request_audit_context: ContextVar[Optional[RequestAuditContext]] = ContextVar(
    "request_audit_context",
    default=None,
)


def _normalize_ip(value: Optional[str]) -> Optional[str]:
    if not value:
        return None
    candidate = value.strip()
    if not candidate:
        return None
    if candidate.startswith("["):
        end = candidate.find("]")
        if end > 0:
            candidate = candidate[1:end]
    elif candidate.count(":") == 1 and "." in candidate:
        candidate = candidate.rsplit(":", 1)[0]
    if candidate.lower().startswith("::ffff:") and "." in candidate:
        candidate = candidate[7:]
    try:
        return str(ip_address(candidate))
    except ValueError:
        return None


def _first_forwarded_ip(header: str) -> Optional[str]:
    for part in header.split(","):
        ip = _normalize_ip(part)
        if ip:
            return ip
    return None


def build_request_audit_context(request: Request) -> RequestAuditContext:
    forwarded_for = (request.headers.get("x-forwarded-for") or "").strip()[:512] or None
    peer_ip = _normalize_ip(request.client.host if request.client else None)
    ip = _first_forwarded_ip(forwarded_for) if forwarded_for else None
    ip_source = "x-forwarded-for" if ip else None
    if not ip:
        ip = _normalize_ip(request.headers.get("x-real-ip"))
        ip_source = "x-real-ip" if ip else None
    if not ip:
        ip = peer_ip
        ip_source = "peer" if ip else None
    return RequestAuditContext(
        ip=ip,
        ip_source=ip_source,
        peer_ip=peer_ip,
        forwarded_for=forwarded_for,
        user_agent=(request.headers.get("user-agent") or "").strip()[:300] or None,
        method=request.method[:12],
        path=request.url.path[:240],
    )


def set_request_audit_context(
    context: RequestAuditContext,
) -> Token[Optional[RequestAuditContext]]:
    return _request_audit_context.set(context)


def reset_request_audit_context(token: Token[Optional[RequestAuditContext]]) -> None:
    _request_audit_context.reset(token)


def get_request_audit_context() -> Optional[RequestAuditContext]:
    return _request_audit_context.get()
