"use client";

import { ScrollText } from "lucide-react";
import DeviceLogs from "@/components/DeviceLogs";
import { Badge, PageHeader } from "@/components/admin/ui";

export default function LogsWorkspace({
  token,
  isAdmin,
}: {
  token: string;
  isAdmin: boolean;
}) {
  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Investigate"
        title="Device logs"
        description="Live tester diagnostics from Guard devices. Logs can contain device identifiers; handle them as operational data."
        actions={
          <Badge className="border-warning/25 bg-warning-soft text-warning-fg">
            <ScrollText className="h-3.5 w-3.5" />
            Live diagnostic stream
          </Badge>
        }
      />
      <DeviceLogs token={token} isAdmin={isAdmin} />
    </div>
  );
}
