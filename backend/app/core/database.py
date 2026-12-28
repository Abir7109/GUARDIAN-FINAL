from __future__ import annotations

from collections.abc import Generator

from sqlalchemy import create_engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from app.core.config import get_settings


class Base(DeclarativeBase):
    pass


def _make_engine():
    settings = get_settings()
    is_sqlite = settings.database_url.startswith("sqlite")
    connect_args = {}
    engine_options = {"pool_pre_ping": True, "future": True}
    if is_sqlite:
        connect_args = {"check_same_thread": False, "timeout": 30}
    else:
        # Neon free computes scale to zero after 5 minutes idle. Recycle pooled
        # connections before that window and fail fast on unreachable DBs so
        # Render health checks surface database outages instead of hanging.
        connect_args = {"connect_timeout": 10}
        engine_options["pool_recycle"] = 300
    return create_engine(
        settings.database_url,
        connect_args=connect_args,
        **engine_options,
    )


engine = _make_engine()
SessionLocal = sessionmaker(bind=engine, autoflush=False, autocommit=False, expire_on_commit=False)


def get_db() -> Generator[Session, None, None]:
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
