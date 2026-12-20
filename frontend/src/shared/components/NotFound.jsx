import { Link } from 'react-router';
import PublicPage from '../../legal/PublicPage';
import { usePageTitle } from './AppLayout';
import { EmptyState } from './ui';

/** Custom 404 page for any URL the app doesn't know, inside the signed-in layout. */
export default function NotFound() {
  usePageTitle('Page not found');
  return (
    <EmptyState icon="search" title="404 · Page not found" text="The page you opened doesn't exist or was moved.">
      <Link to="/dashboard" className="mt-4 text-sm font-bold text-brand no-underline">Back to dashboard →</Link>
    </EmptyState>
  );
}

/** The same page for signed-out visitors, instead of sending them to sign in first. */
export function PublicNotFound() {
  return (
    <PublicPage title="Page not found" description="This RentEase page doesn't exist or was moved.">
      <EmptyState icon="search" title="404 · Page not found" text="The page you opened doesn't exist or was moved.">
        <Link to="/login" className="mt-4 text-sm font-bold text-brand no-underline">Go to sign in →</Link>
      </EmptyState>
    </PublicPage>
  );
}
