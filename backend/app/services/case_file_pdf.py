from __future__ import annotations

from datetime import datetime, timezone
from io import BytesIO
from pathlib import Path
from typing import Any
from xml.sax.saxutils import escape

from PIL import Image as PILImage
from PIL import ImageOps
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.lib.utils import ImageReader
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import (
    Image as ReportLabImage,
    Paragraph,
    SimpleDocTemplate,
    Spacer,
    Table,
    TableStyle,
)

from app.core.config import get_settings
from app.core.security import decrypt_sensitive
from app.models.entities import (
    GdIntakeAttachment,
    GdIntakeSubmission,
    Incident,
    ReportDraft,
    TrustedContact,
)
from app.services.case_file import DRAFT_DISCLAIMER

BENGALI_FONT = "GuardianBengali"
FALLBACK_FONT = "Helvetica"
FONT_CANDIDATES = (
    "C:/Windows/Fonts/Nirmala.ttc",
    "/usr/share/fonts/truetype/noto/NotoSansBengali-Regular.ttf",
    "/usr/share/fonts/opentype/noto/NotoSansBengali-Regular.otf",
    "/usr/share/fonts/truetype/noto/NotoSansBengali-Regular.ttf",
)


def _clean(value: Any) -> str:
    text = "" if value is None else str(value)
    return text.replace("\ufffd", "-").replace("\x00", "").strip()


def _font() -> tuple[str, bool]:
    settings = get_settings()
    candidates = [settings.emergency_pdf_font_path, *FONT_CANDIDATES]
    for candidate in candidates:
        if not candidate:
            continue
        path = Path(candidate)
        if not path.is_file():
            continue
        try:
            pdfmetrics.registerFont(TTFont(BENGALI_FONT, str(path)))
            return BENGALI_FONT, True
        except Exception:  # noqa: BLE001 - use the guaranteed built-in font
            continue
    return FALLBACK_FONT, False


def _safe_paragraph(value: Any, style: ParagraphStyle, unicode_ok: bool) -> Paragraph:
    text = _clean(value)
    if not unicode_ok:
        text = text.encode("latin-1", "replace").decode("latin-1")
    return Paragraph(escape(text).replace("\n", "<br/>"), style)


def _link_paragraph(label: str, url: str, style: ParagraphStyle, unicode_ok: bool) -> Paragraph:
    text = _clean(label)
    if not unicode_ok:
        text = text.encode("latin-1", "replace").decode("latin-1")
    href = escape(url, {'"': "&quot;"})
    return Paragraph(f'<a href="{href}" color="#1D6B48">{escape(text)}</a>', style)


MAX_PDF_IMAGE_PIXELS = 25_000_000
MAX_PDF_IMAGE_EDGE = 1400


def _prepare_pdf_image(data: bytes) -> BytesIO | None:
    try:
        with PILImage.open(BytesIO(data)) as raw:
            if raw.width <= 0 or raw.height <= 0:
                return None
            if raw.width * raw.height > MAX_PDF_IMAGE_PIXELS:
                return None
            raw.seek(0)
            image = ImageOps.exif_transpose(raw)
            if image.mode == "P" and "transparency" in image.info:
                image = image.convert("RGBA")
            if image.mode in {"RGBA", "LA"}:
                rgba = image.convert("RGBA")
                background = PILImage.new("RGB", rgba.size, (255, 255, 255))
                background.paste(rgba, mask=rgba.getchannel("A"))
                image = background
            else:
                image = image.convert("RGB")
            image.thumbnail((MAX_PDF_IMAGE_EDGE, MAX_PDF_IMAGE_EDGE))
            output = BytesIO()
            image.save(output, format="JPEG", quality=78, optimize=True)
            output.seek(0)
            return output
    except Exception:  # noqa: BLE001 - corrupt images fall back to a download link
        return None


def _image_flowable(data: bytes, max_width: float, max_height: float) -> ReportLabImage | None:
    prepared = _prepare_pdf_image(data)
    if prepared is None:
        return None
    try:
        pixel_width, pixel_height = ImageReader(prepared).getSize()
        if pixel_width <= 0 or pixel_height <= 0:
            return None
        scale = min(max_width / pixel_width, max_height / pixel_height, 0.75)
        prepared.seek(0)
        return ReportLabImage(
            prepared,
            width=pixel_width * scale,
            height=pixel_height * scale,
        )
    except Exception:  # noqa: BLE001 - reportlab must not fail PDF generation
        return None


def _footer(canvas, doc) -> None:
    canvas.saveState()
    canvas.setFillColor(colors.HexColor("#5F6862"))
    canvas.setFont(FALLBACK_FONT, 7.5)
    canvas.drawString(18 * mm, 12 * mm, "Guardian AI - emergency contact copy - not an official GD")
    canvas.drawRightString(192 * mm, 12 * mm, f"Page {doc.page}")
    canvas.restoreState()


def render_case_file_pdf(
    draft: ReportDraft,
    incident: Incident,
    contact: TrustedContact,
    payload: dict[str, Any],
    location: dict[str, Any] | None = None,
) -> bytes:
    font_name, unicode_ok = _font()
    styles = getSampleStyleSheet()
    body = ParagraphStyle(
        "GuardianBody",
        parent=styles["BodyText"],
        fontName=font_name,
        fontSize=9.5,
        leading=14,
        textColor=colors.HexColor("#1F2421"),
        spaceAfter=4,
    )
    small = ParagraphStyle(
        "GuardianSmall",
        parent=body,
        fontSize=8,
        leading=11,
        textColor=colors.HexColor("#5F6862"),
    )
    heading = ParagraphStyle(
        "GuardianHeading",
        parent=body,
        fontSize=20,
        leading=24,
        textColor=colors.HexColor("#1F2421"),
        spaceAfter=6,
    )
    warning = ParagraphStyle(
        "GuardianWarning",
        parent=body,
        fontSize=10,
        leading=14,
        textColor=colors.HexColor("#B94444"),
        spaceAfter=8,
    )

    buffer = BytesIO()
    doc = SimpleDocTemplate(
        buffer,
        pagesize=A4,
        leftMargin=18 * mm,
        rightMargin=18 * mm,
        topMargin=18 * mm,
        bottomMargin=20 * mm,
        title="Guardian AI draft case file",
        author="Guardian AI",
        subject="Draft emergency case file for a trusted contact",
    )
    story = [
        Paragraph("GUARDIAN AI", heading),
        Paragraph("Draft emergency case file for trusted contact", body),
        Spacer(1, 3 * mm),
        _safe_paragraph(DRAFT_DISCLAIMER, warning, unicode_ok),
        _safe_paragraph(
            "This document is a draft prepared to help the contact understand the incident. "
            "It is not an official General Diary filing and must not be presented as one.",
            body,
            unicode_ok,
        ),
    ]
    if unicode_ok:
        story.append(
            _safe_paragraph(
                "এটি শুধুমাত্র একটি খসড়া। এটি সরকারি জিডি নয়।",
                warning,
                unicode_ok,
            )
        )

    story.extend([Spacer(1, 4 * mm), Paragraph("Incident", heading)])
    rows = [
        ("Incident reference", incident.id),
        ("Title", incident.title),
        ("Category", incident.category.replace("_", " ")),
        ("Status", incident.status.replace("_", " ")),
        ("Occurred", _clean(payload.get("occurred_at"))),
        ("Contact", f"{contact.name} ({contact.relationship_label})"),
        ("Contact language", contact.preferred_language),
        ("Location", payload.get("location") or "Not provided"),
    ]
    if location:
        rows.append(
            (
                "Shared coordinates",
                f"{location.get('latitude')}, {location.get('longitude')} "
                f"(accuracy {location.get('accuracy_meters') or 'unknown'} m)",
            )
        )
    else:
        rows.append(("Shared coordinates", "Not included or consent not granted"))
    rows.extend(
        [
            ("Device", payload.get("device_description") or "Not provided"),
            ("IMEI", payload.get("imei_masked") or "Not provided"),
            ("Draft prepared", datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")),
        ]
    )
    table = Table(
        [
            [
                _safe_paragraph(label, small, unicode_ok),
                _safe_paragraph(value, body, unicode_ok),
            ]
            for label, value in rows
        ],
        colWidths=[38 * mm, 132 * mm],
    )
    table.setStyle(
        TableStyle(
            [
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("LINEBELOW", (0, 0), (-1, -1), 0.25, colors.HexColor("#D9DDD8")),
                ("LEFTPADDING", (0, 0), (-1, -1), 0),
                ("RIGHTPADDING", (0, 0), (-1, -1), 4),
                ("TOPPADDING", (0, 0), (-1, -1), 4),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 4),
            ]
        )
    )
    story.extend([table, Spacer(1, 5 * mm), Paragraph("Narrative", heading)])
    story.append(_safe_paragraph(payload.get("narrative") or "Not provided", body, unicode_ok))

    story.extend([Spacer(1, 4 * mm), Paragraph("What has been done", heading)])
    actions = payload.get("actions_completed") or []
    if actions:
        for action in actions:
            story.append(_safe_paragraph(f"- {action}", body, unicode_ok))
    else:
        story.append(_safe_paragraph("No completed protection actions were recorded.", body, unicode_ok))

    missing = payload.get("missing_information") or []
    story.extend([Spacer(1, 4 * mm), Paragraph("Missing information", heading)])
    if missing:
        for item in missing:
            story.append(_safe_paragraph(f"- {item}", body, unicode_ok))
    else:
        story.append(_safe_paragraph("No missing fields were recorded.", body, unicode_ok))

    story.extend(
        [
            Spacer(1, 5 * mm),
            Paragraph("Police guidance", heading),
            _safe_paragraph(
                "Call 999 for a police emergency, or contact the nearest Thana. "
                "Ask the police to record an official General Diary; this draft is not a substitute.",
                body,
                unicode_ok,
            ),
        ]
    )
    if unicode_ok:
        story.append(
            _safe_paragraph(
                "পুলিশি জরুরি অবস্থায় ৯৯৯ নম্বরে কল করুন অথবা নিকটতম থানায় যোগাযোগ করুন। "
                "এই খসড়াটি সরকারি জিডি নয়।",
                body,
                unicode_ok,
            )
        )

    story.extend(
        [
            Spacer(1, 4 * mm),
            Paragraph("Draft text", heading),
            _safe_paragraph((draft.draft_text or "")[:2400], body, unicode_ok),
            Spacer(1, 4 * mm),
            _safe_paragraph(
                "Privacy: this link is intended only for the named emergency contact. "
                "Do not forward it publicly. The link expires automatically.",
                small,
                unicode_ok,
            ),
        ]
    )

    doc.build(story, onFirstPage=_footer, onLaterPages=_footer)
    return buffer.getvalue()


def render_gd_intake_pdf(
    draft: ReportDraft,
    incident: Incident,
    submission: GdIntakeSubmission,
    payload: dict[str, Any],
    location: dict[str, Any] | None = None,
    attachments: list[GdIntakeAttachment] | None = None,
    attachment_base_url: str | None = None,
) -> bytes:
    font_name, unicode_ok = _font()
    styles = getSampleStyleSheet()
    body = ParagraphStyle(
        "GdBody",
        parent=styles["BodyText"],
        fontName=font_name,
        fontSize=9.5,
        leading=14,
        textColor=colors.HexColor("#1F2421"),
        spaceAfter=4,
    )
    small = ParagraphStyle(
        "GdSmall",
        parent=body,
        fontSize=8,
        leading=11,
        textColor=colors.HexColor("#5F6862"),
    )
    heading = ParagraphStyle(
        "GdHeading",
        parent=body,
        fontSize=18,
        leading=22,
        textColor=colors.HexColor("#1F2421"),
        spaceAfter=6,
    )
    warning = ParagraphStyle(
        "GdWarning",
        parent=body,
        fontSize=10,
        leading=14,
        textColor=colors.HexColor("#B94444"),
        spaceAfter=8,
    )

    buffer = BytesIO()
    doc = SimpleDocTemplate(
        buffer,
        pagesize=A4,
        leftMargin=18 * mm,
        rightMargin=18 * mm,
        topMargin=18 * mm,
        bottomMargin=20 * mm,
        title="Guardian AI GD intake draft",
        author="Guardian AI",
        subject="Draft General Diary information supplied by the reporter",
    )
    story = [
        Paragraph("GUARDIAN AI", heading),
        Paragraph("GD intake draft - reporter supplied information", body),
        Spacer(1, 3 * mm),
        _safe_paragraph(DRAFT_DISCLAIMER, warning, unicode_ok),
        _safe_paragraph(
            "This document is a draft prepared from information supplied by the reporter. "
            "It is not an official General Diary and must be reviewed before filing.",
            body,
            unicode_ok,
        ),
    ]
    if unicode_ok:
        story.append(
            _safe_paragraph(
                "এটি শুধুমাত্র একটি খসড়া। এটি সরকারি জিডি নয়।",
                warning,
                unicode_ok,
            )
        )

    reporter_phone = decrypt_sensitive(submission.reporter_phone_encrypted) or "Not provided"
    imei = decrypt_sensitive(submission.imei_encrypted) or "Not provided"
    nid = decrypt_sensitive(submission.nid_encrypted) or "Not provided"
    story.extend([Spacer(1, 4 * mm), Paragraph("Incident", heading)])
    rows = [
        ("Incident reference", incident.id),
        ("Title", incident.title),
        ("Category", incident.category.replace("_", " ")),
        ("Status", incident.status.replace("_", " ")),
        ("Occurred", _clean(payload.get("occurred_at"))),
        ("Location", submission.location_label or payload.get("location") or "Not provided"),
        ("Thana", submission.thana or "Not provided"),
        ("District", submission.district or "Not provided"),
        ("Device", payload.get("device_description") or "Not provided"),
        ("Draft prepared", datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")),
    ]
    if location:
        rows.append(
            (
                "Shared coordinates",
                f"{location.get('latitude')}, {location.get('longitude')} "
                f"(accuracy {location.get('accuracy_meters') or 'unknown'} m)",
            )
        )
    table = Table(
        [
            [
                _safe_paragraph(label, small, unicode_ok),
                _safe_paragraph(value, body, unicode_ok),
            ]
            for label, value in rows
        ],
        colWidths=[38 * mm, 132 * mm],
    )
    table.setStyle(
        TableStyle(
            [
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("LINEBELOW", (0, 0), (-1, -1), 0.25, colors.HexColor("#D9DDD8")),
                ("LEFTPADDING", (0, 0), (-1, -1), 0),
                ("RIGHTPADDING", (0, 0), (-1, -1), 4),
                ("TOPPADDING", (0, 0), (-1, -1), 4),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 4),
            ]
        )
    )
    story.extend([table, Spacer(1, 5 * mm), Paragraph("Reporter supplied details", heading)])
    reporter_rows = [
        ("Reporter", submission.reporter_name),
        ("Phone", reporter_phone),
        ("Full IMEI", imei),
        ("NID", nid),
        ("GD already filed", "Yes" if submission.already_filed_gd else "No"),
    ]
    if submission.already_filed_gd:
        reporter_rows.extend(
            [
                ("GD number", submission.gd_number or "Not provided"),
                (
                    "GD date",
                    submission.gd_date.strftime("%Y-%m-%d")
                    if submission.gd_date
                    else "Not provided",
                ),
                ("GD thana", submission.gd_thana or "Not provided"),
            ]
        )
    reporter_table = Table(
        [
            [
                _safe_paragraph(label, small, unicode_ok),
                _safe_paragraph(value, body, unicode_ok),
            ]
            for label, value in reporter_rows
        ],
        colWidths=[38 * mm, 132 * mm],
    )
    reporter_table.setStyle(
        TableStyle(
            [
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("LINEBELOW", (0, 0), (-1, -1), 0.25, colors.HexColor("#D9DDD8")),
                ("LEFTPADDING", (0, 0), (-1, -1), 0),
                ("RIGHTPADDING", (0, 0), (-1, -1), 4),
                ("TOPPADDING", (0, 0), (-1, -1), 4),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 4),
            ]
        )
    )
    story.extend(
        [
            reporter_table,
            Spacer(1, 5 * mm),
            Paragraph("Narrative", heading),
            _safe_paragraph(
                submission.narrative
                or payload.get("narrative")
                or "Not provided",
                body,
                unicode_ok,
            ),
        ]
    )
    if submission.notes:
        story.extend(
            [
                Spacer(1, 3 * mm),
                Paragraph("Reporter notes", heading),
                _safe_paragraph(submission.notes, body, unicode_ok),
            ]
        )
    attachment_list = list(attachments) if attachments is not None else None
    attachment_count = (
        len(attachment_list)
        if attachment_list is not None
        else (payload.get("attachment_count") or 0)
    )
    story.extend(
        [
            Spacer(1, 4 * mm),
            Paragraph("Attached evidence", heading),
        ]
    )
    if attachment_list is None:
        story.append(
            _safe_paragraph(
                f"{attachment_count} file(s) were uploaded with the form.",
                body,
                unicode_ok,
            )
        )
    elif not attachment_list:
        story.append(
            _safe_paragraph("No files were uploaded with the form.", body, unicode_ok)
        )
    else:
        story.append(
            _safe_paragraph(
                f"{attachment_count} file(s) were uploaded with the form. "
                "Images are shown below; every attachment can be opened with its secure link.",
                body,
                unicode_ok,
            )
        )
        for index, attachment in enumerate(attachment_list, start=1):
            size_kb = max(1, round(attachment.size_bytes / 1024))
            story.append(Spacer(1, 3 * mm))
            story.append(
                _safe_paragraph(
                    f"Proof {index}: {attachment.file_name} "
                    f"({attachment.mime_type}, {size_kb} KB)",
                    body,
                    unicode_ok,
                )
            )
            attachment_url = (
                f"{attachment_base_url.rstrip('/')}/{attachment.id}"
                if attachment_base_url
                else None
            )
            if attachment_url:
                story.append(
                    _link_paragraph(
                        "Open original attachment", attachment_url, small, unicode_ok
                    )
                )
            if attachment.mime_type.startswith("image/"):
                image = _image_flowable(attachment.data, 160 * mm, 110 * mm)
                if image is not None:
                    story.append(Spacer(1, 2 * mm))
                    story.append(image)
                else:
                    story.append(
                        _safe_paragraph(
                            "Image preview is unavailable in this PDF."
                            + (
                                " Open the original attachment using the secure link above."
                                if attachment_url
                                else ""
                            ),
                            small,
                            unicode_ok,
                        )
                    )
            else:
                story.append(
                    _safe_paragraph(
                        "Uploaded document."
                        + (
                            " Open it using the secure link above."
                            if attachment_url
                            else ""
                        ),
                        small,
                        unicode_ok,
                    )
                )
    missing = payload.get("missing_information") or []
    story.extend([Spacer(1, 4 * mm), Paragraph("Missing information", heading)])
    if missing:
        for item in missing:
            story.append(_safe_paragraph(f"- {item}", body, unicode_ok))
    else:
        story.append(_safe_paragraph("No missing fields were recorded.", body, unicode_ok))

    story.extend(
        [
            Spacer(1, 5 * mm),
            Paragraph("Police guidance", heading),
            _safe_paragraph(
                "Call 999 for a police emergency, or contact the nearest Thana. "
                "Ask the police to record an official General Diary; this draft is not a substitute.",
                body,
                unicode_ok,
            ),
        ]
    )
    if unicode_ok:
        story.append(
            _safe_paragraph(
                "পুলিশি জরুরি অবস্থায় ৯৯৯ নম্বরে কল করুন অথবা নিকটতম থানায় যোগাযোগ করুন। "
                "এই খসড়াটি সরকারি জিডি নয়।",
                body,
                unicode_ok,
            )
        )
    story.extend(
        [
            Spacer(1, 4 * mm),
            Paragraph("Draft text", heading),
            _safe_paragraph((draft.draft_text or "")[:5000], body, unicode_ok),
            Spacer(1, 4 * mm),
            _safe_paragraph(
                "Privacy: this link is intended only for the reporter. Do not forward it publicly. "
                "The link expires automatically.",
                small,
                unicode_ok,
            ),
        ]
    )

    def gd_footer(canvas, doc) -> None:
        canvas.saveState()
        canvas.setFillColor(colors.HexColor("#5F6862"))
        canvas.setFont(FALLBACK_FONT, 7.5)
        canvas.drawString(18 * mm, 12 * mm, "Guardian AI - GD intake draft - not an official GD")
        canvas.drawRightString(192 * mm, 12 * mm, f"Page {doc.page}")
        canvas.restoreState()

    doc.build(story, onFirstPage=gd_footer, onLaterPages=gd_footer)
    return buffer.getvalue()
