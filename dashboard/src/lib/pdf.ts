import { jsPDF } from "jspdf";
import { CaseFileDetail } from "@/lib/api";

interface PayloadView {
  occurred_at?: string;
  location?: string;
  location_accuracy_meters?: number | null;
  coordinates_available?: boolean;
  device_description?: string;
  imei_masked?: string;
  narrative?: string;
  actions_completed?: string[];
  timeline_count?: number;
  ai_provider?: string;
  ai_model?: string;
  ai_used_fallback?: boolean;
}

export function downloadCaseFilePdf(detail: CaseFileDetail) {
  const doc = new jsPDF({ unit: "pt", format: "a4" });
  const pageWidth = doc.internal.pageSize.getWidth();
  const pageHeight = doc.internal.pageSize.getHeight();
  const margin = 48;
  const contentWidth = pageWidth - margin * 2;
  const payload = (detail.structured_payload || {}) as PayloadView;
  let y = margin;

  const ensureSpace = (needed: number) => {
    if (y + needed > pageHeight - margin - 24) {
      doc.addPage();
      y = margin;
    }
  };

  const addText = (
    text: string,
    size: number,
    style: "normal" | "bold" | "italic" = "normal",
    color: [number, number, number] = [17, 17, 17],
    gap = 6
  ) => {
    doc.setFont("helvetica", style);
    doc.setFontSize(size);
    doc.setTextColor(...color);
    const lines = doc.splitTextToSize(text || " ", contentWidth) as string[];
    for (const line of lines) {
      ensureSpace(size + 2);
      doc.text(line, margin, y);
      y += size + 2;
    }
    y += gap;
  };

  const addSection = (title: string) => {
    ensureSpace(30);
    y += 6;
    doc.setDrawColor(182, 255, 85);
    doc.setLineWidth(2);
    doc.line(margin, y - 4, margin + 24, y - 4);
    y += 4;
    addText(title, 12, "bold", [17, 17, 17], 4);
  };

  addText(detail.disclaimer, 11, "bold", [180, 30, 30], 10);
  addText("Guardian AI Case File", 20, "bold", [17, 17, 17], 2);
  addText(`${detail.title} • ${detail.category.replace(/_/g, " ")}`, 11, "normal", [75, 85, 99], 10);

  addSection("Incident");
  addText(`Incident ID: ${detail.incident_id}`, 10);
  addText(`Status: ${detail.status.replace(/_/g, " ")}`, 10);
  addText(`Review status: ${detail.review_status.replace(/_/g, " ")}`, 10);
  addText(`Case-file status: ${detail.case_file_status.replace(/_/g, " ")}`, 10);
  if (payload.occurred_at) {
    addText(`Occurred at: ${new Date(payload.occurred_at).toLocaleString()}`, 10);
  }
  if (detail.owner?.email) {
    addText(`Owner: ${detail.owner.name || "Not provided"} (${detail.owner.email})`, 10);
  }

  addSection("Device and Location");
  addText(`Device: ${payload.device_description || "Not provided"}`, 10);
  addText(`IMEI (masked): ${payload.imei_masked || "Not provided"}`, 10);
  addText(
    `Location: ${payload.location || "Not provided"}${
      payload.location_accuracy_meters != null
        ? ` (±${Math.round(payload.location_accuracy_meters)}m)`
        : ""
    }`,
    10
  );
  if (detail.coordinates) {
    addText(
      `Coordinates: ${detail.coordinates.latitude.toFixed(5)}, ${detail.coordinates.longitude.toFixed(
        5
      )} • captured ${new Date(detail.coordinates.captured_at).toLocaleString()}`,
      10
    );
  } else if (payload.coordinates_available) {
    addText("Coordinates: available to authorized admins only", 10);
  } else {
    addText("Coordinates: not provided", 10);
  }

  addSection("Narrative");
  addText(payload.narrative || "Not provided", 10, "normal", [17, 17, 17], 8);

  addSection("Protection Actions Completed");
  const actions = payload.actions_completed || [];
  addText(
    actions.length > 0 ? actions.map((action) => `• ${action}`).join("\n") : "None recorded yet",
    10,
    "normal",
    [17, 17, 17],
    8
  );

  addSection("Missing Information");
  const missing = detail.missing_information || [];
  addText(
    missing.length > 0
      ? missing.map((item) => `• ${item}`).join("\n")
      : "Core fields present; verify NID and purchase invoice.",
    10,
    "normal",
    [17, 17, 17],
    8
  );

  addSection("Timeline");
  const timeline = detail.timeline || [];
  if (timeline.length === 0) {
    addText("No timeline events recorded.", 10, "normal", [75, 85, 99], 8);
  } else {
    for (const entry of timeline) {
      addText(
        `${new Date(entry.timestamp).toLocaleString()} • ${entry.event_type} (${entry.actor_role})\n${entry.note}`,
        9,
        "normal",
        [17, 17, 17],
        4
      );
    }
    y += 4;
  }

  addSection("Draft Case File");
  addText(
    detail.draft_text ||
      "No draft text is available yet. The on-device draft will appear after the next sync.",
    10,
    "normal",
    [17, 17, 17],
    8
  );

  if (payload.ai_provider) {
    addText(
      `AI enhancement: ${payload.ai_provider}${
        payload.ai_model ? ` (${payload.ai_model})` : ""
      }${payload.ai_used_fallback ? " • deterministic fallback" : ""}`,
      9,
      "italic",
      [75, 85, 99],
      4
    );
  }
  if (detail.draft_source) {
    addText(
      `Draft source: ${detail.draft_source} • version ${detail.draft_version ?? "?"}${
        detail.draft_created_at
          ? ` • ${new Date(detail.draft_created_at).toLocaleString()}`
          : ""
      }`,
      9,
      "italic",
      [75, 85, 99],
      4
    );
  }

  const pageCount = doc.getNumberOfPages();
  for (let page = 1; page <= pageCount; page += 1) {
    doc.setPage(page);
    doc.setFont("helvetica", "normal");
    doc.setFontSize(8);
    doc.setTextColor(120, 120, 120);
    doc.text(
      `${detail.disclaimer} • Generated ${new Date().toLocaleString()}`,
      margin,
      pageHeight - 24
    );
    doc.text(`Page ${page} of ${pageCount}`, pageWidth - margin, pageHeight - 24, {
      align: "right",
    });
  }

  const date = new Date().toISOString().slice(0, 10);
  doc.save(`case-file-${detail.incident_id.slice(0, 8)}-${date}.pdf`);
}
