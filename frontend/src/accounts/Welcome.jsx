import { Link } from 'react-router';
import Icon from '../shared/components/Icon';
import { usePageTitle } from '../shared/components/AppLayout';
import { dashboardPath } from '../shared/components/guards';
import { useAuth } from '../shared/context/AuthContext';

const ROLE_NAMES = { tenant: 'tenant', owner: 'property owner', manager: 'property manager', admin: 'administrator' };

/** The first steps that matter for each kind of account. */
const NEXT_STEPS = {
  tenant: [
    { to: '/browse', icon: 'search', title: 'Find a place', text: 'Browse vacant units and apply with your preferred move-in date.' },
    { to: '/wallet', icon: 'wallet', title: 'Set up your wallet', text: 'Top up your RentEase Wallet so rent is ready to pay when it is due.' },
    { to: '/profile/edit', icon: 'user', title: 'Complete your profile', text: 'Add a photo and contact number so owners know who is applying.' },
  ],
  owner: [
    { to: '/owner/properties/new', icon: 'building', title: 'Add your first property', text: 'List the property, then add its units with rent and payment terms.' },
    { to: '/owner/applications', icon: 'file', title: 'Review applications', text: 'Approve a tenant and RentEase creates the lease and starts billing.' },
    { to: '/profile/edit', icon: 'user', title: 'Complete your profile', text: 'Add your contact details so tenants can reach you.' },
  ],
  manager: [
    { to: '/owner/properties', icon: 'building', title: 'See your properties', text: 'Properties appear here once an owner assigns you to them.' },
    { to: '/owner/applications', icon: 'file', title: 'Review applications', text: 'Approve or reject applications for the units you manage.' },
    { to: '/profile/edit', icon: 'user', title: 'Complete your profile', text: 'Add your contact details so owners and tenants can reach you.' },
  ],
};

/** Replaces the wallet step when the test wallet is turned off. */
const RENT_STEP = { to: '/payments', icon: 'receipt', title: 'Keep track of your rent', text: 'Once you have a lease, your bills, balance and receipts appear here.' };

/** Shown once, right after sign-up: a thank-you and the next steps for the new account's role. */
export default function Welcome() {
  usePageTitle('Welcome');
  const { user, walletOn } = useAuth();
  const steps = (NEXT_STEPS[user.role] || []).map((step) => (step.to === '/wallet' && !walletOn ? RENT_STEP : step));

  return (
    <section className="mx-auto grid max-w-3xl gap-6 py-4">
      <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center">
        <span className="mx-auto grid size-16 place-items-center rounded-2xl bg-brand-50 text-brand ring-8 ring-brand-50/40">
          <Icon name="check" size={30} />
        </span>
        <h2 className="m-0 mt-5 text-2xl font-bold text-slate-800">Thanks for joining, {user.first_name || user.username}!</h2>
        <p className="m-0 mt-2 text-sm leading-relaxed text-slate-500">
          Your {ROLE_NAMES[user.role] || ''} account is ready and you are signed in. Here is where to start.
        </p>
      </div>

      <ol className="m-0 grid list-none gap-3 p-0 sm:grid-cols-3">
        {steps.map((step) => (
          <li key={step.to}>
            <Link to={step.to} className="grid h-full gap-2 rounded-2xl border border-slate-200 bg-white p-5 text-inherit no-underline transition hover:border-brand">
              <span className="text-brand"><Icon name={step.icon} size={22} /></span>
              <span className="font-bold text-slate-800">{step.title}</span>
              <span className="text-sm leading-relaxed text-slate-500">{step.text}</span>
            </Link>
          </li>
        ))}
      </ol>

      <p className="m-0 text-center">
        <Link to={dashboardPath(user)} className="primary-button no-underline">
          Go to my dashboard <Icon name="arrow" size={18} />
        </Link>
      </p>
    </section>
  );
}
