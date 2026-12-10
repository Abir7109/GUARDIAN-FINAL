from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import get_db
from app.services.emergency_contact import (
    EmergencyContactError,
    render_pdf_for_token,
    twilio_signature_valid,
    update_alert_from_twilio,
)

router = APIRouter(tags=["Emergency Contact Links"])


@router.get("/e/{token}")
def download_emergency_pdf(token: str, db: Session = Depends(get_db)):
    try:
        pdf, alert, filename = render_pdf_for_token(db, token)
    except EmergencyContactError as exc:
        status_code = 410 if exc.code == "expired" else 404
        raise HTTPException(status_code=status_code, detail=exc.detail) from exc
    return Response(
        content=pdf,
        media_type="application/pdf",
        headers={
            "Cache-Control": "no-store, max-age=0",
            "Pragma": "no-cache",
            "X-Robots-Tag": "noindex, nofollow",
            "Content-Disposition": f'inline; filename="{filename}"',
            "Referrer-Policy": "no-referrer",
        },
    )


@router.post("/public/twilio/status")
async def twilio_status_callback(request: Request, db: Session = Depends(get_db)):
    form = await request.form()
    params = {key: str(value) for key, value in form.items()}
    settings = get_settings()
    base = (settings.public_base_url or "").strip().rstrip("/")
    url = f"{base}{request.url.path}" if base else str(request.url)
    query = request.url.query
    if query and "?" not in url:
        url = f"{url}?{query}"
    signature = request.headers.get("X-Twilio-Signature", "")
    if not twilio_signature_valid(url, params, signature):
        raise HTTPException(status_code=403, detail="Invalid Twilio signature")
    alert = update_alert_from_twilio(
        db,
        call_sid=params.get("CallSid"),
        message_sid=params.get("MessageSid") or params.get("SmsSid"),
        call_status=params.get("CallStatus"),
        message_status=params.get("MessageStatus") or params.get("SmsStatus"),
    )
    return {"ok": True, "matched": alert is not None}
