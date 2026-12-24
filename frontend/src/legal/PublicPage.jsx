import { useEffect } from 'react';
import { Link } from 'react-router';
import { ThemeToggle } from '../shared/components/ui';
import { dashboardPath } from '../shared/components/guards';
import { useAuth } from '../shared/context/AuthContext';
import { asset, CONTACT } from '../shared/lib/constants';
import { setPageMeta } from '../shared/lib/meta';
import LegalLinks from './LegalLinks';

/** How to reach the people who run RentEase, from CONTACT in constants.js. */
export function ContactDetails() {
  const { email, address } = CONTACT;
  if (!email && !address) {
    return <p>Contact the RentEase administrator who gave you your referral code.</p>;
  }
  return (
    <address className="not-italic">
      {email && <>Email: <a href={`mailto:${email}`}>{email}</a><br /></>}
      {address && <>Address: {address}</>}
    </address>
  );
}

/** A page anyone can open, signed in or not: privacy policy, terms, or "page not found". */
export default function PublicPage({ title, description, children }) {
  const { user } = useAuth();
  useEffect(() => {
    setPageMeta(title, description);
  }, [title, description]);

  return (
    <div className="public-page">
      <header className="public-header">
        <Link to="/" className="public-brand">
          <img src={asset('brand/rentease-mark.svg')} alt="" width="28" height="28" />
          <span>Rent<em>Ease</em></span>
        </Link>
        <div className="public-header-actions">
          <ThemeToggle />
          {user
            ? <Link to={dashboardPath(user)} className="primary-button no-underline">Dashboard</Link>
            : <Link to="/login" className="primary-button no-underline">Sign in</Link>}
        </div>
      </header>
      <main className="public-main">{children}</main>
      <footer className="public-footer">
        <span>© {new Date().getFullYear()} RentEase</span>
        <LegalLinks />
      </footer>
    </div>
  );
}
