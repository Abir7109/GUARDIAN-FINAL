from __future__ import annotations

from typing import Iterable

SUPER_ADMIN = "super_admin"
ADMIN = "admin"
OPERATOR = "operator"
REVIEWER = "reviewer"
USER = "user"

ELEVATED_ROLES: frozenset[str] = frozenset({SUPER_ADMIN, ADMIN, OPERATOR, REVIEWER})
FULL_ADMIN_ROLES: frozenset[str] = frozenset({SUPER_ADMIN, ADMIN})

_COMMON_READ = {
    "dashboard.read",
    "alerts.read",
    "incidents.read",
    "guard.read",
    "users.read",
    "app_control.read",
    "ai.read",
    "audit.read",
    "reports.read",
}

ROLE_PERMISSIONS: dict[str, frozenset[str]] = {
    SUPER_ADMIN: frozenset({"*"}),
    ADMIN: frozenset(
        {
            *_COMMON_READ,
            "alerts.write",
            "incidents.write",
            "guard.command",
            "guard.command.critical",
            "users.write",
            "users.delete",
            "users.purge",
            "broadcast.send",
            "app_control.write",
            "ai.write",
            "autopilot.manage",
            "audit.export",
        }
    ),
    OPERATOR: frozenset(
        {
            *_COMMON_READ,
            "alerts.write",
            "incidents.write",
            "guard.command",
        }
    ),
    REVIEWER: frozenset(_COMMON_READ),
    USER: frozenset(),
}


def is_elevated_role(role: str) -> bool:
    return role in ELEVATED_ROLES


def is_full_admin_role(role: str) -> bool:
    return role in FULL_ADMIN_ROLES


def role_satisfies(role: str, allowed_roles: Iterable[str]) -> bool:
    allowed = set(allowed_roles)
    if not allowed:
        return False
    if role == SUPER_ADMIN:
        return True
    if role == ADMIN:
        return bool(allowed & {ADMIN, OPERATOR, REVIEWER, USER})
    if role == OPERATOR:
        return bool(allowed & {OPERATOR, REVIEWER, USER})
    if role == REVIEWER:
        return bool(allowed & {REVIEWER, USER})
    if role == USER:
        return USER in allowed
    return False


def role_has_permission(role: str, permission: str) -> bool:
    permissions = ROLE_PERMISSIONS.get(role, frozenset())
    return "*" in permissions or permission in permissions
