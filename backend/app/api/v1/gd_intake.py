from __future__ import annotations

import html
from datetime import datetime, timezone
from typing import Optional

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response
from fastapi.responses import HTMLResponse
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session
from starlette.datastructures import UploadFile as StarletteUploadFile

from app.core.database import get_db
from app.core.rate_limit import gd_intake_rate_limiter, rate_limit_by_ip, rate_limit_by_user
from app.core.security import decrypt_sensitive, get_current_user, require_roles
from app.models.entities import GdIntakeAttachment, GdIntakeLink, GdIntakeSubmission, Incident, User
from app.services import gd_intake as service

public_router = APIRouter(tags=["Public GD intake"])
app_router = APIRouter(prefix="/guard/gd-intake", tags=["GD intake"])
admin_router = APIRouter(prefix="/admin/gd-intake", tags=["Admin GD intake"])


class GdIntakeLinkRequest(BaseModel):
    incident_id: Optional[str] = Field(default=None, max_length=36)
    client_incident_id: Optional[str] = Field(default=None, max_length=64)
    trigger_channel: Optional[str] = Field(default=None, max_length=32)
    trigger_sender_masked: Optional[str] = Field(default=None, max_length=120)
    trigger_sender_phone: Optional[str] = Field(default=None, max_length=32)
    trigger_package: Optional[str] = Field(default=None, max_length=120)
    chat_available: bool = True


class GdIntakeDeliveryRequest(BaseModel):
    success: bool
    message_id: Optional[str] = Field(default=None, max_length=255)
    error: Optional[str] = Field(default=None, max_length=500)


def _no_store(response: Response) -> None:
    response.headers["Cache-Control"] = "no-store"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Content-Security-Policy"] = (
        "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; "
        "form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
    )


def _html_response(body: str, status_code: int = 200) -> HTMLResponse:
    response = HTMLResponse(body, status_code=status_code)
    _no_store(response)
    return response


def _request_base(request: Request) -> str:
    return str(request.base_url).rstrip("/")


def _error_page(message: str, status_code: int) -> HTMLResponse:
    body = f"""<!doctype html>
<html lang="bn"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Guardian AI GD intake</title>
<style>
body{{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;background:#f4f6f3;color:#1f2421}}
main{{max-width:720px;margin:0 auto;padding:32px 18px}}
.card{{background:#fff;border:1px solid #d9ddd8;border-radius:16px;padding:24px;box-shadow:0 8px 30px rgba(26,42,33,.06)}}
h1{{font-size:24px;margin:0 0 12px}}p{{line-height:1.6}}.warn{{color:#b94444;font-weight:600}}
a{{color:#1d6b48}}
</style></head><body><main><div class="card">
<h1>GD তথ্য ফর্ম</h1><p class="warn">{html.escape(message)}</p>
<p>এটি একটি খসড়া জিডি তথ্য ফর্ম; সরকারি জিডি নয়। প্রয়োজনে ৯৯৯ বা নিকটতম থানায় যোগাযোগ করুন।</p>
<p>This is a draft GD information form, not an official General Diary.</p>
</div></main></body></html>"""
    return _html_response(body, status_code)


def _esc(value: object) -> str:
    return html.escape(str(value or ""), quote=True)


def _is_truthy(value: object) -> bool:
    return str(value or "").strip().lower() in {"1", "true", "yes", "on"}


_PUBLIC_ERROR_HINTS: dict[str, str] = {
    "invalid_imei": "IMEI সঠিক নয়। ১৫ ডিজিটের IMEI দিন (ফোনে *#06# ডায়াল করুন) অথবা খালি রাখুন। / IMEI must be 15 digits; leave it blank if you do not know it.",
    "invalid_phone": "মোবাইল নম্বর সঠিক নয় — যেমন 01712345678 দিন। / Use a valid mobile number like 01712345678.",
    "missing_reporter_name": "আপনার নাম লিখুন। / Your name is required.",
    "invalid_reporter_name": "আপনার পূর্ণ নাম লিখুন। / Enter your full name.",
    "invalid_narrative": "ঘটনার বিবরণ অন্তত ১৫ অক্ষরের হতে হবে। / Describe what happened in at least 15 characters.",
    "invalid_nid": "NID ১০, ১৩ বা ১৭ ডিজিটের হতে হবে, অথবা খালি রাখুন। / NID must be 10, 13, or 17 digits, or leave it blank.",
    "invalid_gd_date": "জিডি তারিখ সঠিক নয়। / GD date is invalid.",
    "invalid_occurred_at": "ঘটনার তারিখ ও সময় সঠিক নয়। / Incident date and time is invalid.",
    "too_many_files": "সর্বোচ্চ ৫টি ফাইল আপলোড করুন। / Upload at most 5 files.",
    "file_too_large": "প্রতিটি ফাইল ৫ MB বা কম হতে হবে। / Each file must be 5 MB or smaller.",
    "uploads_too_large": "সব ফাইল মিলিয়ে ২০ MB বা কম হতে হবে। / Files must total 20 MB or less.",
    "invalid_attachment": "শুধু JPEG, PNG, WebP বা PDF ফাইল দিন। / Attachments must be JPEG, PNG, WebP, or PDF.",
}


def _form_page(
    link: GdIntakeLink,
    submission: Optional[GdIntakeSubmission],
    raw_token: str,
    *,
    values: Optional[dict[str, str]] = None,
    error: Optional[str] = None,
    error_code: Optional[str] = None,
    status_code: int = 200,
) -> HTMLResponse:
    if submission is not None:
        final_token = (
            decrypt_sensitive(submission.final_token_encrypted)
            if submission.status == "finalized"
            else None
        )
        final_link = (
            f'<p><a href="../gd-final/{html.escape(final_token)}">Download draft PDF / খসড়া PDF ডাউনলোড</a></p>'
            if final_token
            else ""
        )
        if submission.status == "failed":
            status_note = (
                '<p class="warn">আপনার তথ্য সংরক্ষিত হয়েছে, কিন্তু খসড়া তৈরি করা যায়নি। '
                "অ্যাডমিন পুনরায় চেষ্টা করলে এখানে ডাউনলোড লিংক দেখা যাবে।</p>"
                "<p>Your information was saved, but the draft could not be prepared yet. "
                "An admin can retry; the download link will appear here afterwards.</p>"
            )
        else:
            status_note = (
                "<p>আপনার তথ্য জমা হয়েছে। Guardian AI একটি খসড়া PDF তৈরি করছে।</p>"
                "<p>Your information was submitted. Guardian AI is preparing a draft PDF. "
                f"Status: <strong>{html.escape(submission.status)}</strong>.</p>"
            )
        body = f"""<!doctype html>
<html lang="bn"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>GD intake submitted</title>
<style>
body{{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;background:#f4f6f3;color:#1f2421}}
main{{max-width:720px;margin:0 auto;padding:32px 18px}}
.card{{background:#fff;border:1px solid #d9ddd8;border-radius:16px;padding:24px;box-shadow:0 8px 30px rgba(26,42,33,.06)}}
h1{{font-size:24px;margin:0 0 12px}}p{{line-height:1.6}}.warn{{color:#b94444;font-weight:600}}
a{{color:#1d6b48}}
</style></head><body><main><div class="card">
<h1>ধন্যবাদ / Thank you</h1>
{status_note}
{final_link}
<p class="warn">এটি সরকারি জিডি নয়। / This is not an official GD.</p>
</div></main></body></html>"""
        return _html_response(body)

    vals = values or {}
    error_html = ""
    if error:
        error_html = (
            '<div class="err" role="alert">'
            f'{html.escape(_PUBLIC_ERROR_HINTS.get(error_code or "", error))}'
            "</div>"
        )
    already_filed = _is_truthy(vals.get("already_filed_gd"))
    already_checked = " checked" if already_filed else ""
    gd_hidden = "" if already_filed else " hidden"

    body = f"""<!doctype html>
<html lang="bn"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Guardian AI GD intake</title>
<style>
:root{{color-scheme:light}}
body{{margin:0;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;background:#f4f6f3;color:#1f2421}}
main{{max-width:760px;margin:0 auto;padding:24px 14px 48px}}
header{{margin-bottom:16px}}
h1{{font-size:26px;margin:0 0 8px}}h2{{font-size:18px;margin:24px 0 10px}}
.card{{background:#fff;border:1px solid #d9ddd8;border-radius:16px;padding:22px;box-shadow:0 8px 30px rgba(26,42,33,.06)}}
p,label,small{{line-height:1.5}}small{{color:#5f6862}}
.warn{{color:#b94444;font-weight:600}}
.grid{{display:grid;grid-template-columns:1fr;gap:14px}}
@media(min-width:640px){{.grid.two{{grid-template-columns:1fr 1fr}}}}
label{{display:block;font-weight:650;margin-bottom:6px}}
input,select,textarea{{width:100%;box-sizing:border-box;border:1px solid #c9d0c8;border-radius:10px;padding:12px;font:inherit;background:#fff}}
textarea{{min-height:130px}}input[type=checkbox]{{width:auto;margin-right:8px}}
.field{{margin-bottom:4px}}.req{{color:#b94444}}
button{{width:100%;border:0;border-radius:12px;padding:15px;font:inherit;font-weight:750;background:#1d6b48;color:#fff;margin-top:20px}}
.check{{display:flex;align-items:flex-start;gap:8px}}.check label{{font-weight:500;margin:0}}
.note{{background:#fff8e8;border:1px solid #ead8a8;border-radius:12px;padding:12px;margin:16px 0}}
.err{{background:#fdecec;border:1px solid #f0b8b8;border-radius:12px;padding:12px;margin:16px 0;color:#8f2f2f;font-weight:600}}
.hint{{display:block;margin-top:4px;color:#5f6862}}
</style></head><body><main>
<header><h1>মোবাইল উদ্ধার / GD তথ্য ফর্ম</h1>
<p>আপনার কাছে থাকা তথ্য ও ছবি দিয়ে Guardian AI একটি জিডি খসড়া তৈরি করবে।</p></header>
<div class="card">
{error_html}
<div class="note"><strong>এটি সরকারি জিডি নয়।</strong> ফাইল করার আগে নিকটতম থানায় যাচাই করুন। পুলিশি জরুরি প্রয়োজনে ৯৯৯ নম্বরে কল করুন।<br>
This form creates a draft only. It is not an official General Diary.</div>
<p><small>শুধু নাম ও মোবাইল নম্বর আবশ্যক। বাকি তথ্য যতটুকু জানা আছে দিন — অসম্পূর্ণ তথ্যও জমা দিতে পারবেন। / Only your name and mobile number are required. Share whatever else you know; partial details are welcome.</small></p>
<form method="post" enctype="multipart/form-data" action="{html.escape(raw_token)}">
<div class="grid two">
<div class="field"><label>আপনার নাম <span class="req">*</span></label><input name="reporter_name" maxlength="160" required autocomplete="name" value="{_esc(vals.get("reporter_name"))}"></div>
<div class="field"><label>মোবাইল নম্বর <span class="req">*</span></label><input name="reporter_phone" maxlength="32" required inputmode="tel" placeholder="01712345678" value="{_esc(vals.get("reporter_phone"))}"></div>
<div class="field"><label>IMEI (ঐচ্ছিক / optional)</label><input name="imei" maxlength="20" inputmode="numeric" placeholder="123456789012345" value="{_esc(vals.get("imei"))}"><small class="hint">ফোনে <strong>*#06#</strong> ডায়াল করলে IMEI দেখা যায়; না জানলে খালি রাখুন। / Dial *#06# on the phone to find it; leave blank if you do not know it.</small></div>
<div class="field"><label>ফোনের ব্র্যান্ড</label><input name="device_brand" maxlength="80" placeholder="Samsung" value="{_esc(vals.get("device_brand"))}"></div>
<div class="field"><label>মডেল</label><input name="device_model" maxlength="120" placeholder="Galaxy A15" value="{_esc(vals.get("device_model"))}"></div>
<div class="field"><label>ঘটনার তারিখ ও সময়</label><input type="datetime-local" name="occurred_at" value="{_esc(vals.get("occurred_at"))}"></div>
<div class="field"><label>স্থান / এলাকা</label><input name="location_label" maxlength="255" placeholder="বাসা/রাস্তা/এলাকা" value="{_esc(vals.get("location_label"))}"></div>
<div class="field"><label>থানা</label><input name="thana" maxlength="120" placeholder="যেমন: মিরপুর" value="{_esc(vals.get("thana"))}"></div>
<div class="field"><label>জেলা</label><input name="district" maxlength="120" placeholder="ঢাকা" value="{_esc(vals.get("district"))}"></div>
<div class="field"><label>NID (ঐচ্ছিক)</label><input name="nid" maxlength="20" inputmode="numeric" placeholder="10, 13, or 17 digits" value="{_esc(vals.get("nid"))}"></div>
</div>
<h2>ঘটনার বিবরণ</h2>
<textarea name="narrative" maxlength="4000" placeholder="কীভাবে, কোথায়, কখন ফোনটি হারিয়েছে বা চুরি হয়েছে—যা মনে আছে লিখুন।">{_esc(vals.get("narrative"))}</textarea>
<h2>আগে GD হয়েছে?</h2>
<div class="check"><input type="checkbox" id="filed" name="already_filed_gd" onchange="document.getElementById('gdFields').hidden=!this.checked"{already_checked}><label for="filed">হ্যাঁ, আগে GD করেছি / A GD was already filed</label></div>
<div id="gdFields"{gd_hidden}>
<div class="grid two" style="margin-top:12px">
<div class="field"><label>GD নম্বর</label><input name="gd_number" maxlength="120" value="{_esc(vals.get("gd_number"))}"></div>
<div class="field"><label>GD তারিখ</label><input type="datetime-local" name="gd_date" value="{_esc(vals.get("gd_date"))}"></div>
<div class="field"><label>GD থানা</label><input name="gd_thana" maxlength="120" value="{_esc(vals.get("gd_thana"))}"></div>
</div></div>
<h2>ছবি / কাগজপত্র</h2>
<p><small>সর্বোচ্চ ৫টি ফাইল; প্রতিটি ৫ MB, মোট ২০ MB। JPEG, PNG, WebP বা PDF।{ ' ত্রুটির পর ফাইল আবার যুক্ত করতে হবে। / After an error, please re-attach the files.' if error else ''}</small></p>
<input type="file" name="files" accept="image/jpeg,image/png,image/webp,application/pdf" multiple>
<h2>অতিরিক্ত নোট (ঐচ্ছিক)</h2>
<textarea name="notes" maxlength="1000" style="min-height:80px">{_esc(vals.get("notes"))}</textarea>
<button type="submit">তথ্য জমা দিন / Submit information</button>
</form>
</div>
<p><small>আপনার তথ্য শুধু এই ফোন উদ্ধার মামলার খসড়া তৈরিতে ব্যবহার হবে। লিংকটি শেয়ার করবেন না।</small></p>
</main></body></html>"""
    return _html_response(body, status_code)


@public_router.get("/gd/{token}", response_class=HTMLResponse)
def public_gd_intake_form(
    token: str,
    _: None = Depends(rate_limit_by_ip(gd_intake_rate_limiter, scope="gd_public")),
    db: Session = Depends(get_db),
):
    try:
        link = service.link_for_token(db, token)
    except service.GdIntakeError as exc:
        status = 410 if exc.code in {"expired", "revoked"} else 404
        return _error_page(exc.detail, status)
    submission = service.submission_for_link(db, link.id)
    if submission is None and link.status in {
        "created",
        "awaiting_chat",
        "chat_sent",
        "chat_failed",
        "sms_sent",
    }:
        link.opened_at = link.opened_at or datetime.now(timezone.utc)
        link.status = "opened"
        db.commit()
    return _form_page(link, submission, token)


@public_router.post("/gd/{token}", response_class=HTMLResponse)
async def public_gd_intake_submit(
    token: str,
    request: Request,
    _: None = Depends(rate_limit_by_ip(gd_intake_rate_limiter, scope="gd_public")),
    db: Session = Depends(get_db),
):
    try:
        link = service.link_for_token(db, token)
    except service.GdIntakeError as exc:
        status = 410 if exc.code in {"expired", "revoked"} else 404
        return _error_page(exc.detail, status)
    existing = service.submission_for_link(db, link.id)
    if existing is not None:
        return _form_page(link, existing, token)

    form = await request.form()
    raw = {key: str(value) for key, value in form.items() if not isinstance(value, StarletteUploadFile)}
    uploads: list[service.IntakeUpload] = []
    for value in form.getlist("files"):
        if not isinstance(value, StarletteUploadFile):
            continue
        data = await value.read(service.MAX_FILE_BYTES + 1)
        await value.close()
        if value.filename and data:
            uploads.append(
                service.IntakeUpload(
                    file_name=value.filename,
                    mime_type=value.content_type or "",
                    data=data,
                )
            )
            if len(uploads) > service.MAX_FILES:
                break
    if len(uploads) > service.MAX_FILES:
        return _form_page(
            link,
            None,
            token,
            values=raw,
            error=f"Upload at most {service.MAX_FILES} files.",
            error_code="too_many_files",
            status_code=400,
        )
    try:
        fields = service.parse_fields(raw)
        submission = await service.process_submission(
            db,
            link,
            fields,
            uploads,
            base_url=_request_base(request),
        )
    except service.GdIntakeError as exc:
        existing_after_error = service.submission_for_link(db, link.id)
        if existing_after_error is not None:
            return _form_page(link, existing_after_error, token)
        if exc.code in {"expired", "revoked"}:
            return _error_page(exc.detail, 410)
        if exc.code in {"missing_incident", "missing_context", "not_found"}:
            return _error_page(exc.detail, 400)
        return _form_page(
            link,
            None,
            token,
            values=raw,
            error=exc.detail,
            error_code=exc.code,
            status_code=400,
        )
    return _form_page(link, submission, token)


@public_router.get("/gd-final/{token}", response_class=Response)
def public_gd_final_pdf(
    token: str,
    request: Request,
    _: None = Depends(rate_limit_by_ip(gd_intake_rate_limiter, scope="gd_public")),
    db: Session = Depends(get_db),
):
    try:
        pdf, submission = service.render_final_pdf_for_token(
            db, token, base_url=_request_base(request)
        )
    except service.GdIntakeError as exc:
        status = 410 if exc.code in {"expired", "revoked"} else 404
        return _error_page(exc.detail, status)
    response = Response(content=pdf, media_type="application/pdf")
    response.headers["Content-Disposition"] = (
        f'attachment; filename="guardian-gd-draft-{submission.incident_id[:8]}.pdf"'
    )
    _no_store(response)
    return response


@public_router.get(
    "/gd-final/{token}/attachments/{attachment_id}", response_class=Response
)
def public_gd_final_attachment(
    token: str,
    attachment_id: str,
    _: None = Depends(rate_limit_by_ip(gd_intake_rate_limiter, scope="gd_public")),
    db: Session = Depends(get_db),
):
    try:
        attachment = service.attachment_for_final_token(db, token, attachment_id)
    except service.GdIntakeError as exc:
        status = 410 if exc.code in {"expired", "revoked"} else 404
        return _error_page(exc.detail, status)
    safe_name = (
        attachment.file_name.replace('"', "_").replace("\r", "_").replace("\n", "_")
    )
    disposition = "inline" if attachment.mime_type.startswith("image/") else "attachment"
    response = Response(content=attachment.data, media_type=attachment.mime_type)
    response.headers["Content-Disposition"] = f'{disposition}; filename="{safe_name}"'
    _no_store(response)
    return response


def _find_incident(
    db: Session, user: User, body: GdIntakeLinkRequest
) -> Incident:
    incident: Optional[Incident] = None
    if body.incident_id:
        incident = db.get(Incident, body.incident_id)
    elif body.client_incident_id:
        incident = (
            db.query(Incident)
            .filter(
                Incident.client_incident_id == body.client_incident_id,
                Incident.user_id == user.id,
                Incident.deleted_at.is_(None),
            )
            .first()
        )
    else:
        raise HTTPException(status_code=400, detail="incident_id or client_incident_id is required")
    if incident is None or incident.user_id != user.id or incident.deleted_at is not None:
        raise HTTPException(status_code=404, detail="Incident not found")
    return incident


@app_router.post("/links")
async def create_intake_link(
    body: GdIntakeLinkRequest,
    request: Request,
    _: None = Depends(rate_limit_by_user(gd_intake_rate_limiter)),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    incident = _find_incident(db, user, body)
    try:
        link, raw_token, created = service.ensure_intake_link(
            db,
            incident,
            user=user,
            base_url=_request_base(request),
            trigger_channel=body.trigger_channel,
            trigger_sender_masked=body.trigger_sender_masked,
            trigger_sender_phone=body.trigger_sender_phone,
            trigger_package=body.trigger_package,
            chat_available=body.chat_available,
        )
    except service.GdIntakeError as exc:
        status = 410 if exc.code == "revoked" else 400
        raise HTTPException(status_code=status, detail=exc.detail) from exc

    sms_result = None
    if (
        not body.chat_available
        and link.status == "created"
        and service.submission_for_link(db, link.id) is None
    ):
        try:
            sms_result = await service.deliver_link_sms(
                db, link, base_url=_request_base(request)
            )
        except service.GdIntakeError as exc:
            status = 410 if exc.code == "revoked" else 400
            raise HTTPException(status_code=status, detail=exc.detail) from exc

    return {
        "link": service.serialize_link(link),
        "token": raw_token,
        "intake_url": f"{service.public_base(_request_base(request))}/gd/{raw_token}",
        "created": created,
        "sms": sms_result,
    }


@app_router.post("/links/{link_id}/delivery")
async def report_link_delivery(
    link_id: str,
    body: GdIntakeDeliveryRequest,
    request: Request,
    _: None = Depends(rate_limit_by_user(gd_intake_rate_limiter)),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    link = db.get(GdIntakeLink, link_id)
    if link is None or link.user_id != user.id:
        raise HTTPException(status_code=404, detail="GD intake link not found")
    if link.status in {"submitted", "processing", "finalized", "revoked"}:
        return {"link": service.serialize_link(link), "sms_fallback": None}
    try:
        result = await service.report_chat_delivery(
            db,
            link,
            success=body.success,
            message_id=body.message_id,
            error=body.error,
            base_url=_request_base(request),
        )
    except service.GdIntakeError as exc:
        status = 410 if exc.code == "revoked" else 400
        raise HTTPException(status_code=status, detail=exc.detail) from exc
    db.refresh(link)
    return {"link": service.serialize_link(link), **result}


@admin_router.get("")
def list_gd_intake(
    limit: int = Query(default=100, ge=1, le=500),
    status_filter: Optional[str] = Query(default=None, alias="status", max_length=32),
    incident_id: Optional[str] = Query(default=None, max_length=36),
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    submission_query = db.query(GdIntakeSubmission)
    link_query = db.query(GdIntakeLink)
    if status_filter:
        submission_query = submission_query.filter(GdIntakeSubmission.status == status_filter)
        link_query = link_query.filter(GdIntakeLink.status == status_filter)
    if incident_id:
        submission_query = submission_query.filter(GdIntakeSubmission.incident_id == incident_id)
        link_query = link_query.filter(GdIntakeLink.incident_id == incident_id)
    submissions = (
        submission_query.order_by(GdIntakeSubmission.created_at.desc()).limit(limit).all()
    )
    links = link_query.order_by(GdIntakeLink.created_at.desc()).limit(limit).all()
    return {
        "submissions": [service.serialize_submission(db, row) for row in submissions],
        "links": [service.serialize_link(row) for row in links],
    }


@admin_router.get("/submissions/{submission_id}")
def get_gd_intake_submission(
    submission_id: str,
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    submission = db.get(GdIntakeSubmission, submission_id)
    if submission is None:
        raise HTTPException(status_code=404, detail="GD intake submission not found")
    return service.serialize_submission(db, submission)


@admin_router.get("/attachments/{attachment_id}")
def download_gd_attachment(
    attachment_id: str,
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    attachment = db.get(GdIntakeAttachment, attachment_id)
    if attachment is None:
        raise HTTPException(status_code=404, detail="Attachment not found")
    response = Response(content=attachment.data, media_type=attachment.mime_type)
    response.headers["Content-Disposition"] = (
        f'attachment; filename="{attachment.file_name.replace(chr(34), "_")}"'
    )
    _no_store(response)
    return response


@admin_router.post("/links/{link_id}/resend")
async def resend_gd_link(
    link_id: str,
    request: Request,
    _: None = Depends(rate_limit_by_user(gd_intake_rate_limiter)),
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    link = db.get(GdIntakeLink, link_id)
    if link is None:
        raise HTTPException(status_code=404, detail="GD intake link not found")
    if link.status in {"submitted", "processing", "finalized", "revoked"}:
        raise HTTPException(status_code=409, detail="This intake link can no longer be resent")
    if service.link_is_expired(link):
        service.refresh_link_token(db, link)
    try:
        result = await service.deliver_link_sms(db, link, base_url=_request_base(request))
    except service.GdIntakeError as exc:
        status = 410 if exc.code == "revoked" else 400
        raise HTTPException(status_code=status, detail=exc.detail) from exc
    db.refresh(link)
    return {"link": service.serialize_link(link), "sms": result}


@admin_router.post("/links/{link_id}/revoke")
def revoke_gd_link(
    link_id: str,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    link = db.get(GdIntakeLink, link_id)
    if link is None:
        raise HTTPException(status_code=404, detail="GD intake link not found")
    service.revoke_link(db, link, admin)
    return {"link": service.serialize_link(link)}


@admin_router.post("/submissions/{submission_id}/finalize")
async def retry_gd_finalize(
    submission_id: str,
    request: Request,
    _: None = Depends(rate_limit_by_user(gd_intake_rate_limiter)),
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    submission = db.get(GdIntakeSubmission, submission_id)
    if submission is None:
        raise HTTPException(status_code=404, detail="GD intake submission not found")
    try:
        submission = await service.finalize_submission(
            db, submission, base_url=_request_base(request), force=True
        )
    except service.GdIntakeError as exc:
        status = 410 if exc.code == "revoked" else 400
        raise HTTPException(status_code=status, detail=exc.detail) from exc
    return service.serialize_submission(db, submission)


@admin_router.post("/submissions/{submission_id}/resend-final")
async def resend_gd_final(
    submission_id: str,
    request: Request,
    _: None = Depends(rate_limit_by_user(gd_intake_rate_limiter)),
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    submission = db.get(GdIntakeSubmission, submission_id)
    if submission is None:
        raise HTTPException(status_code=404, detail="GD intake submission not found")
    if submission.status != "finalized":
        raise HTTPException(status_code=409, detail="Finalize the submission before resending")
    service.ensure_final_token(db, submission)
    link = db.get(GdIntakeLink, submission.link_id)
    if link is None:
        raise HTTPException(status_code=404, detail="GD intake link not found")
    try:
        result = await service.deliver_link_sms(
            db, link, base_url=_request_base(request), submission=submission
        )
    except service.GdIntakeError as exc:
        status = 410 if exc.code == "revoked" else 400
        raise HTTPException(status_code=status, detail=exc.detail) from exc
    return {"submission": service.serialize_submission(db, submission), "sms": result}
