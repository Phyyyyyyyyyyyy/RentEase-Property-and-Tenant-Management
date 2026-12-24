import PublicPage, { ContactDetails } from './PublicPage';

const UPDATED = 'December 24, 2026';

/**
 * Privacy policy. It describes what this code actually stores and sends; update it
 * whenever that changes (a new upload, a new outside service, analytics...).
 */
export default function Privacy() {
  return (
    <PublicPage title="Privacy policy" description="What personal data RentEase collects, why, where it is stored, and your rights over it.">
      <article className="legal-doc">
        <h1>Privacy policy</h1>
        <p className="legal-updated">Last updated: {UPDATED}</p>

        <p>
          RentEase helps property owners, property managers and tenants manage rentals. This page explains what
          personal data we keep, why, and what you can do about it. We handle personal data in line with the
          Philippine Data Privacy Act of 2012 (Republic Act No. 10173).
        </p>

        <h2>What we collect</h2>
        <ul>
          <li><strong>Your account:</strong> name, username, email address, contact number, optional profile photo, your role, and the referral code you signed up with. Your password is stored only as a salted hash; nobody can read it.</li>
          <li><strong>Rental records:</strong> rental applications (preferred move-in date and your message), leases, rent bills, utility bills, payments and receipts.</li>
          <li><strong>Wallet activity:</strong> top-ups and payments made with the RentEase Wallet. The wallet is a sandbox: it holds test credits, not real money, and we never ask for card or bank details.</li>
          <li><strong>Property listings:</strong> details and photos that owners add about their properties and units.</li>
          <li><strong>Notifications</strong> we send you inside the app.</li>
          <li><strong>Security data:</strong> when you last signed in, and your IP address for a short time to limit password guessing and mass sign-ups.</li>
        </ul>

        <h2>Why we use it</h2>
        <ul>
          <li>To run your account and show you the pages for your role.</li>
          <li>To let tenants apply for units, and owners and managers review them.</li>
          <li>To bill rent, record payments, and produce receipts and statements.</li>
          <li>To keep the service secure.</li>
        </ul>
        <p>We do not sell your data, show ads, or use tracking or analytics tools.</p>

        <h2>Who can see it</h2>
        <ul>
          <li><strong>Property owners and their managers</strong> see the details of tenants who apply for or rent their units, and those tenants' payments.</li>
          <li><strong>Tenants</strong> see the owner's name and the details of the property they rent or apply for.</li>
          <li><strong>Administrators</strong> manage accounts and referral codes.</li>
        </ul>

        <h2>Services we use</h2>
        <ul>
          <li><strong>Render</strong> hosts the website.</li>
          <li><strong>Supabase</strong> stores the database and uploaded images in a private storage bucket.</li>
          <li><strong>Google Gemini</strong> powers the optional AI assistant. Only when you use it, the text you type, and any receipt image or property details you ask it to read, are sent to Google to produce an answer. Don't use the assistant if you don't want that.</li>
          <li><strong>Stripe</strong> runs the optional card payment demo, in test mode only. If you try it, we send Stripe the amount and a record number, not your name or email. The test card is typed on Stripe's own page, and RentEase never sees it. Don't enter a real card.</li>
          <li><strong>Sentry</strong> may alert us when the website has an error. It receives the type of error and where in our code it happened, not your name, your email or what you typed.</li>
        </ul>

        <h2>Cookies and local storage</h2>
        <p>We use only what the site needs to work, so there is no cookie banner:</p>
        <ul>
          <li><code>sessionid</code> keeps you signed in (up to 14 days, or until you sign out).</li>
          <li><code>csrftoken</code> protects your forms from being submitted by other websites.</li>
          <li><code>rentease-theme</code> (stored in your browser, not a cookie) remembers light or dark mode.</li>
        </ul>

        <h2>How long we keep it</h2>
        <p>
          We keep your account and rental records while your account is active, and payment records as long as
          they are needed for accounting. An administrator can deactivate your account at your request.
        </p>

        <h2>Your rights</h2>
        <p>
          You can see and correct your details on your profile page at any time. You can also ask for a copy of your
          data, ask us to delete or stop using it, or complain to the National Privacy Commission
          (<a href="https://privacy.gov.ph" target="_blank" rel="noreferrer">privacy.gov.ph</a>).
        </p>

        <h2>Contact</h2>
        <ContactDetails />
      </article>
    </PublicPage>
  );
}
