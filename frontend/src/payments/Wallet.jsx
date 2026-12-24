import { useState } from 'react';
import { Link } from 'react-router';
import { usePageTitle } from '../shared/components/AppLayout';
import { Field, FormErrors, LoadError, PageHeader, PageSkeleton } from '../shared/components/ui';
import { useApi } from '../shared/hooks/useApi';
import { formatDate, peso } from '../shared/lib/format';
import { useForm } from '../shared/hooks/useForm';
import { api } from '../shared/lib/api';
import { useAuth } from '../shared/context/AuthContext';
import { WalletOffNotice } from './payments';
import DemoCheckout from './DemoCheckout';

const GATEWAYS = { mock_gcash: 'GCash', mock_maya: 'Maya' };
const MAX_TOP_UP = 50000; // the server checks this too

const LABELS = {
  sandbox_top_up: 'Sandbox top-up', rent_payment: 'Rent paid', rent_received: 'Rent received',
  utility_payment: 'Utility bill paid', utility_received: 'Utility bill received',
};

export default function Wallet() {
  usePageTitle('Digital Wallet', 'Wallet');
  const { user, walletOn } = useAuth();
  const { data, error, reload } = useApi('/wallet/');
  const topUpForm = useForm({ amount: '', gateway: 'mock_gcash' });
  const isTenant = user.role === 'tenant';
  const [cashInOpen, setCashInOpen] = useState(false);
  const [checkout, setCheckout] = useState(null); // { amount, gateway } while the demo pay screens are open

  const startCheckout = (event) => {
    event.preventDefault();
    const { amount, gateway } = topUpForm.values;
    const valid = /^\d+(\.\d{1,2})?$/.test(amount) && Number(amount) >= 1 && Number(amount) <= MAX_TOP_UP;
    topUpForm.setErrors(valid ? {} : { amount: ['Enter an amount from ₱1 to ₱50,000.'] });
    if (valid) setCheckout({ amount, gateway });
  };

  const topUp = async () => {
    try {
      const result = await api('/wallet/top-ups/', { method: 'POST', body: checkout });
      topUpForm.setValue('amount', '');
      setCashInOpen(false);
      return result;
    } finally {
      reload();
    }
  };

  return (
    <div className="grid gap-6">
      <PageHeader title="" />
      {error && <LoadError error={error} />}
      {!data && !error && <PageSkeleton />}
      {data && <>
        <section className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-line bg-white p-5 sm:p-6">
          <div><span className="text-xs font-bold uppercase tracking-wider text-slate-500">{walletOn ? 'Available balance' : 'Test balance (not real money)'}</span>
            <strong className="mt-1 block text-3xl font-bold text-slate-900">{peso(data.balance)}</strong>
            <span className="text-xs font-semibold text-accent-700"></span></div>
          {isTenant && walletOn && <div className="flex flex-wrap gap-2">
            <button type="button" onClick={() => setCashInOpen((open) => !open)} className="secondary-button">
              {cashInOpen ? 'Close cash in' : 'Cash In'}
            </button>
            <Link to="/payments" className="primary-button">Pay rent or utilities</Link>
          </div>}
        </section>

        {!walletOn && <WalletOffNotice role={user.role} />}
        {isTenant && walletOn && cashInOpen && <section className="grid gap-3 rounded-2xl border border-line bg-white p-5 sm:p-6">
          <div><h2 className="m-0 text-base font-bold text-slate-900">Cash in / top up</h2>
            <p className="m-0 mt-1 text-sm text-slate-500">Choose a mock gateway and add test funds. Each sandbox top-up is capped at ₱50,000.</p></div>
          <form className="form-stack max-w-xl" onSubmit={startCheckout} noValidate>
            <FormErrors errors={topUpForm.errors} />
            <div className="form-grid two items-start">
              <Field label="Mock gateway" error={topUpForm.errors.gateway}>
                <select {...topUpForm.bind('gateway')}><option value="mock_gcash">Mock GCash</option><option value="mock_maya">Mock Maya</option></select>
              </Field>
              <Field label="Amount (₱)" error={topUpForm.errors.amount}>
                <input {...topUpForm.bind('amount')} type="number" min="1" max="50000" step="0.01" placeholder="1,000.00" />
              </Field>
            </div>
            <div className="form-actions"><button type="submit" className="primary-button">Continue to mock {GATEWAYS[topUpForm.values.gateway]}</button></div>
          </form>
        </section>}

        <section className="rounded-2xl border border-line bg-white p-5 sm:p-6">
          <h2 className="m-0 text-base font-bold text-slate-900">Wallet activity</h2>
          {data.history.length ? <ul className="m-0 mt-3 grid list-none gap-0 p-0">
            {data.history.map((item) => <li key={item.id} className="flex flex-wrap items-center justify-between gap-3 border-b border-line py-3 last:border-0">
              <div><strong className="block text-sm text-slate-900">{LABELS[item.type] || 'Wallet transaction'}</strong>
                <span className="text-xs text-slate-500">{item.note}{item.reference && ` · ${item.reference}`} · {formatDate(item.created_at, 'M j, Y g:i A')}</span></div>
              <div className="text-right"><strong className="block text-sm text-slate-900">{['sandbox_top_up', 'rent_received', 'utility_received'].includes(item.type) ? '+' : '−'}{peso(item.amount)}</strong>
                {item.payment_id && <Link to={`/payments/receipt/${item.payment_id}`} className="text-xs font-semibold text-brand">Receipt</Link>}
              </div>
            </li>)}
          </ul> : <p className="m-0 mt-2 text-sm text-slate-500">No wallet activity yet.</p>}
        </section>
      </>}
      {checkout && <DemoCheckout gateway={GATEWAYS[checkout.gateway]} amount={checkout.amount}
        onPay={topUp} onClose={() => setCheckout(null)} />}
    </div>
  );
}
