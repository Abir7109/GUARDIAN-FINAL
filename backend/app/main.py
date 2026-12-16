from __future__ import annotations

from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.api.v1 import (
    admin,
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
from app.services.autopilot import autopilot_engine
from app.services.seed import seed_initial_data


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
    try:
        yield
    finally:
        await autopilot_engine.stop()


def create_app() -> FastAPI:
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
