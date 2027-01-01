/**
 * The website's privacy notice: who runs it, who serves it, what stays in the visitor's browser,
 * and where the deployment guide says what an ArchSim server of your own stores.
 */
import { ShieldCheck } from "lucide-react";

const OPERATOR = "Majid Abarghooei";
const CONTACT = "abarghooeimajid@gmail.com";

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section aria-label={title}>
      <h2>{title}</h2>
      {children}
    </section>
  );
}

export function PrivacyPage() {
  return (
    <main id="main" className="mx-auto max-w-3xl px-4 py-14 sm:px-6 sm:py-20">
      <p className="inline-flex items-center gap-2 rounded-full border border-line bg-surface px-3 py-1 text-[13px] font-medium text-ink-2">
        <ShieldCheck className="size-3.5 text-accent" aria-hidden /> This website
      </p>
      <h1 className="mt-5 font-display text-[40px] font-semibold leading-[1.05] tracking-[-0.04em] text-ink sm:text-[52px]">Privacy</h1>
      <p className="mt-5 text-[17px] leading-relaxed text-ink-2">
        This website keeps nothing about you: it is static pages, with no accounts, no analytics, no cookies and no third-party scripts.
      </p>

      <div className="doc-prose mt-10">
        <Section title="Who runs it">
          <p>
            {OPERATOR}, who wrote ArchSim. Write to <a href={`mailto:${CONTACT}`}>{CONTACT}</a> about anything on this page.
          </p>
        </Section>

        <Section title="Who serves it">
          <p>
            GitHub Pages serves archsim.io, and Cloudflare Pages serves archsim.coderator.dev. Each sees the requests your browser makes to it:
            your IP address, the page you asked for and your browser, under{" "}
            <a href="https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement">GitHub&apos;s privacy statement</a>{" "}
            and <a href="https://www.cloudflare.com/privacypolicy/">Cloudflare&apos;s privacy policy</a>.
          </p>
        </Section>

        <Section title="In your browser">
          <p>The theme you pick, in your browser&apos;s own storage. It is not sent anywhere.</p>
        </Section>

        <Section title="If you host ArchSim">
          <p>
            The data stays on your server. The deployment guide lists <a href="/docs/deployment/#13-privacy">what a server stores</a>, for
            your own privacy notice.
          </p>
        </Section>
      </div>
    </main>
  );
}
