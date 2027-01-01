import type { Metadata } from "next";
import { PrivacyPage } from "@/components/site/PrivacyPage";
import { pageMetadata } from "@/lib/site/site";

export const metadata: Metadata = pageMetadata({
  title: "Privacy",
  description: "What archsim.io keeps about you: nothing. Who runs the website, who serves it, and what stays in your browser.",
  path: "/privacy/",
});

/** The website's privacy notice, which its footer links to. */
export default function Privacy() {
  return <PrivacyPage />;
}
