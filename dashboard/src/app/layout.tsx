import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Guardian AI — Security & Incident Administration",
  description: "Administrative and incident review console for Guardian AI Bangladesh",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body className="min-h-screen bg-[#E8ECE7] text-[#1F2421] antialiased selection:bg-[#6F8773]/20 selection:text-[#1F2421]">
        {children}
      </body>
    </html>
  );
}
