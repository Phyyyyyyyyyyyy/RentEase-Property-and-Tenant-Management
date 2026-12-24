import { Link } from 'react-router';
import PublicPage, { ContactDetails } from './PublicPage';

const UPDATED = 'December 24, 2026';

export default function Terms() {
  return (
    <PublicPage title="Terms of use" description="The rules for using RentEase as a tenant, property owner, property manager or administrator.">
      <article className="legal-doc">
        <h1>Terms of use</h1>
        <p className="legal-updated">Last updated: {UPDATED}</p>

        <p>
          By creating an account or using RentEase you agree to these terms. Please also read
          our <Link to="/privacy">privacy policy</Link>.
        </p>

        <h2>Accounts</h2>
        <ul>
          <li>You need a referral code to sign up. The code decides your account type.</li>
          <li>Give accurate details and keep your password to yourself. You are responsible for what happens under your account.</li>
          <li>Administrators may deactivate accounts that break these terms.</li>
        </ul>

        <h2>What RentEase does, and doesn't do</h2>
        <ul>
          <li>RentEase is a tool for keeping rental records. The rental agreement itself is between the property owner and the tenant.</li>
          <li>Owners are responsible for their listings being accurate and lawful, and for the rent and terms they set.</li>
          <li>Rent bills and balances are worked out from the lease terms entered in the app. If something looks wrong, check with the owner.</li>
        </ul>

        <h2>The RentEase Wallet</h2>
        <p>
          The wallet is a sandbox for testing. Its balance is made of test credits with no cash value: top-ups don't
          take real money, and a wallet balance can't be withdrawn. A payment counts toward your rent only as
          recorded in RentEase. While the wallet is turned off, past activity stays visible but it can't be topped up
          or used to pay.
        </p>
        <p>
          Paying by card, where it is offered, is also a test: it uses Stripe's test mode and takes no real money.
          Use only the test card shown, never a real one.
        </p>

        <h2>Acceptable use</h2>
        <ul>
          <li>Don't try to access other people's records, or get around the security of the site.</li>
          <li>Don't upload anything unlawful, offensive, or that you don't have the right to share.</li>
          <li>Don't use the site to send spam, or to harass other users.</li>
        </ul>

        <h2>The AI assistant</h2>
        <p>
          The assistant can make mistakes. Check what it drafts, such as a property listing or the amount on a
          receipt, before you save it.
        </p>

        <h2>Availability and liability</h2>
        <p>
          We try to keep RentEase running and your data safe, but the service is provided as is, without
          guarantees. It may be slow to wake up or briefly unavailable. To the extent the law allows, we aren't
          liable for losses caused by using or being unable to use it.
        </p>

        <h2>Changes</h2>
        <p>We may update these terms. The date at the top shows the latest version.</p>

        <h2>Contact</h2>
        <ContactDetails />
      </article>
    </PublicPage>
  );
}
