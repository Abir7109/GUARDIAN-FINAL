from __future__ import annotations

import logging
import re
import threading
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.api.v1 import (
    admin,
    admin_auth,
    ai,
    app_control,
    auth,
    diagnostics,
    emergency,
    gd_intake,
    guard,
    incidents,
    protection,
    users,
)
from app.core.config import get_settings
from app.core.database import Base, SessionLocal, engine
from app.core.request_context import (
    build_request_audit_context,
    reset_request_audit_context,
    set_request_audit_context,
)
from app.rag.pipeline import HybridRAGPipeline
from app.services.admin_push import admin_push_engine
from app.services.autopilot import autopilot_engine
from app.services.guard_dark_watch import guard_dark_watch_engine
from app.services.seed import seed_initial_data
from app.services.uninstall_watch import uninstall_watch_engine

logger = logging.getLogger(__name__)


def broadcast_pending_update_pushes_on_startup() -> None:
    """Announce releases queued via migration without blocking server startup."""
    if get_settings().database_url.startswith("sqlite"):
        return
    from app.services.update_push import broadcast_pending_update_pushes

    db = SessionLocal()
    try:
        broadcast_pending_update_pushes(db)
    except Exception:  # noqa: BLE001 - startup worker is best-effort
        logger.warning("Release update push broadcast failed", exc_info=True)
    finally:
        db.close()


class SensitiveAccessLogFilter(logging.Filter):
    _PATH_RE = re.compile(r"(/(?:gd|gd-final|capture)/)([^/?#\s]+)")

    def filter(self, record: logging.LogRecord) -> bool:
        if record.name != "uvicorn.access" or not isinstance(record.args, tuple):
            return True
        if len(record.args) < 3 or not isinstance(record.args[2], str):
            return True
        args = list(record.args)
        args[2] = self._PATH_RE.sub(r"\1[redacted]", args[2])
        record.args = tuple(args)
        return True


@asynccontextmanager
async def lifespan(_: FastAPI):
    Base.metadata.create_all(bind=engine)
    db = SessionLocal()
    try:
        seed_initial_data(db)
        HybridRAGPipeline().ingest_default_if_empty(db)
    finally:
        db.close()
    await autopilot_engine.start()
    await uninstall_watch_engine.start()
    await guard_dark_watch_engine.start()
    await admin_push_engine.start()
    threading.Thread(
        target=broadcast_pending_update_pushes_on_startup,
        name="guardian-update-push",
        daemon=True,
    ).start()
    try:
        yield
    finally:
        await admin_push_engine.stop()
        await guard_dark_watch_engine.stop()
        await uninstall_watch_engine.stop()
        await autopilot_engine.stop()


def create_app() -> FastAPI:
    access_logger = logging.getLogger("uvicorn.access")
    if not any(isinstance(item, SensitiveAccessLogFilter) for item in access_logger.filters):
        access_logger.addFilter(SensitiveAccessLogFilter())
    settings = get_settings()
    settings.validate_for_environment()
    app = FastAPI(
        title="Guardian AI API",
        version="1.0.0",
        description="AI-powered mobile theft response, digital account protection, and incident management API for Bangladesh.",
        lifespan=lifespan,
    )
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origins,
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    @app.middleware("http")
    async def request_audit_context_middleware(request: Request, call_next):
        token = set_request_audit_context(build_request_audit_context(request))
        try:
            return await call_next(request)
        finally:
            reset_request_audit_context(token)

    @app.get("/health")
    def health():
        return {"status": "ok", "service": "guardian-ai-backend"}

    app.include_router(auth.router, prefix="/api/v1")
    app.include_router(admin_auth.router, prefix="/api/v1")
    app.include_router(users.router, prefix="/api/v1")
    app.include_router(incidents.router, prefix="/api/v1")
    app.include_router(protection.router, prefix="/api/v1")
    app.include_router(emergency.router, prefix="/api/v1")
    app.include_router(guard.router, prefix="/api/v1")
    app.include_router(app_control.router, prefix="/api/v1")
    app.include_router(ai.router, prefix="/api/v1")
    app.include_router(admin.router, prefix="/api/v1")
    app.include_router(diagnostics.router, prefix="/api/v1")
    app.include_router(gd_intake.public_router)
    app.include_router(gd_intake.app_router, prefix="/api/v1")
    app.include_router(gd_intake.admin_router, prefix="/api/v1")
    return app


app = create_app()
