import { Link } from 'react-router';

/** Privacy and Terms links, shown under the sign-in forms and in the app sidebar. */
export default function LegalLinks({ className = '' }) {
  return (
    <nav className={`legal-links ${className}`} aria-label="Legal">
      <Link to="/privacy">Privacy</Link>
      <span aria-hidden="true">·</span>
      <Link to="/terms">Terms</Link>
    </nav>
  );
}
