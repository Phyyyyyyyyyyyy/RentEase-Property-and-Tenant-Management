import { useEffect, useRef, useState } from 'react';
import Icon from '../shared/components/Icon';
import { BusyButton, Field } from '../shared/components/ui';
import { peso } from '../shared/lib/format';

const DEMO_NUMBER = '0900 000 0000';
const DEMO_CODE = '123456';
const STEPS = ['number', 'code', 'confirm'];
const OUTCOMES = [
  ['success', 'Payment goes through'],
  ['balance', 'Not enough balance'],
  ['timeout', 'Payment times out'],
];
const FAILURES = {
  balance: ['Not enough balance', 'The pretend account does not have enough money. Nothing was added to your wallet.'],
  timeout: ['Payment timed out', 'The pretend gateway took too long to answer. Nothing was added to your wallet.'],
  cancelled: ['Payment cancelled', 'You cancelled the payment. Nothing was added to your wallet.'],
};

const wait = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });

/**
 * A pretend GCash/Maya payment for the sandbox wallet: number, code, confirm, result.
 *
 * It uses RentEase's own look (no GCash or Maya branding) and says "Demo" on every step. The number
 * and code never leave this component; only `onPay` talks to the server, and only for a success.
 */
export default function DemoCheckout({ gateway, amount, onPay, onClose }) {
  const dialog = useRef(null);
  const heading = useRef(null);
  const codeInput = useRef(null);
  const paying = useRef(false);
  const [step, setStep] = useState('number');
  const [number, setNumber] = useState(DEMO_NUMBER);
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [outcome, setOutcome] = useState('success');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  useEffect(() => {
    if (!dialog.current.open) dialog.current.showModal();
  }, []);
  // Each new step starts at its heading (read out by screen readers); the code step is ready to type in.
  useEffect(() => { (codeInput.current || heading.current).focus(); }, [step]);

  const finish = (title, text, reference) => {
    setResult({ ok: Boolean(reference), title, text, reference });
    setStep('result');
  };

  const pay = async () => {
    if (paying.current) return;
    paying.current = true;
    setBusy(true);
    try {
      await wait(outcome === 'timeout' ? 2500 : 900);
      if (outcome !== 'success') {
        finish(...FAILURES[outcome]);
        return;
      }
      const paid = await onPay();
      finish('Payment successful', `${peso(amount)} in test funds was added to your wallet.`, paid.reference);
    } catch (problem) {
      const reason = Object.values(problem.data?.errors || {}).flat()[0] || problem.message;
      // Without a clear "no" from the server, the top-up may have been saved.
      const unsure = !(problem.status >= 400 && problem.status < 500);
      finish('Payment not completed', unsure ? `${reason} Check your wallet activity before trying again.` : reason);
    } finally {
      paying.current = false;
      setBusy(false);
    }
  };

  const next = (event) => {
    event.preventDefault();
    setError('');
    if (step === 'number') {
      if (!/^09\d{9}$/.test(number.replace(/[\s-]/g, ''))) setError('Enter an 11-digit number that starts with 09.');
      else setStep('code');
    } else if (step === 'code') {
      if (code.trim() !== DEMO_CODE) setError(`That code is not right. The demo code is ${DEMO_CODE}.`);
      else setStep('confirm');
    } else {
      pay();
    }
  };

  // Cancel and Esc show the "cancelled" result first; after a result they close the window.
  const leave = () => {
    if (busy) return;
    if (step === 'result') onClose();
    else finish(...FAILURES.cancelled);
  };

  const startAgain = () => {
    setCode('');
    setOutcome('success');
    setResult(null);
    setStep('number');
  };

  const titles = { number: 'Enter your mobile number', code: 'Enter the code', confirm: 'Check and confirm', result: result?.title };

  return (
    <dialog ref={dialog} aria-labelledby="demo-checkout-title" onClose={onClose}
      onCancel={(event) => { event.preventDefault(); leave(); }}
      className="m-auto w-[calc(100%-2rem)] max-w-md rounded-2xl border border-line bg-white p-0 text-slate-700 shadow-2xl backdrop:bg-black/60">
      <div className="flex items-center justify-between gap-3 border-b border-line px-5 py-3.5">
        <span className="flex items-center gap-2 text-sm font-bold text-slate-900">
          <span className="text-brand"><Icon name="phone" size={18} /></span>Mock {gateway}
        </span>
        <span className="rounded-full bg-accent-50 px-2.5 py-0.5 text-xs font-bold text-accent-700 ring-1 ring-inset ring-accent-200">Demo · no real money</span>
      </div>

      <form className="form-stack p-5" onSubmit={next} noValidate>
        {step !== 'result' && <div className="flex items-end justify-between gap-3">
          <div><span className="block text-xs text-slate-500">Cash in to RentEase Wallet</span>
            <strong className="text-2xl font-bold text-slate-900">{peso(amount)}</strong></div>
          <span className="text-xs font-semibold text-slate-500">Step {STEPS.indexOf(step) + 1} of {STEPS.length}</span>
        </div>}

        {step === 'result' && <span className={`mx-auto grid size-14 place-items-center rounded-full ${
          result.ok ? 'bg-emerald-50 text-emerald-700' : 'bg-red-50 text-red-700'}`}>
          <Icon name={result.ok ? 'check' : 'close'} size={28} />
        </span>}
        <h2 id="demo-checkout-title" ref={heading} tabIndex={-1}
          className={`m-0 text-base font-bold text-slate-900 outline-none ${step === 'result' ? 'text-center' : ''}`}>{titles[step]}</h2>

        {step === 'number' && <Field label="Mobile number" error={error ? [error] : undefined}
          help="Use the demo number. Don't enter your real number or PIN.">
          <input value={number} onChange={(e) => setNumber(e.target.value)} type="tel" inputMode="numeric" autoComplete="off" maxLength={16} />
        </Field>}

        {step === 'code' && <Field label="6-digit code" error={error ? [error] : undefined}
          help={`No text message is sent. The demo code is ${DEMO_CODE}.`}>
          <input ref={codeInput} value={code} onChange={(e) => setCode(e.target.value)} inputMode="numeric" autoComplete="off" maxLength={6} placeholder="••••••" />
        </Field>}

        {step === 'confirm' && <>
          <dl className="m-0 grid gap-2 rounded-xl bg-slate-50 p-4 text-sm">
            {[['From', `Mock ${gateway} · ${number}`], ['To', 'RentEase Wallet'], ['Amount', peso(amount)], ['Fee', peso(0)]].map(([name, value]) => (
              <div key={name} className="flex justify-between gap-4"><dt className="text-slate-500">{name}</dt>
                <dd className="m-0 min-w-0 break-words text-right font-semibold text-slate-900">{value}</dd></div>
            ))}
          </dl>
          <Field label="Demo result" help="Pick what the pretend gateway should answer.">
            <select value={outcome} onChange={(e) => setOutcome(e.target.value)} disabled={busy}>
              {OUTCOMES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
          </Field>
        </>}

        {step === 'result' && <div className="text-center text-sm leading-relaxed text-slate-500">
          <p className="m-0">{result.text}</p>
          {result.reference && <p className="m-0 mt-2">Reference: <strong className="text-slate-900">{result.reference}</strong></p>}
        </div>}

        <div className="form-actions">
          {step !== 'result' && <>
            <button type="button" className="secondary-button" onClick={leave} disabled={busy}>Cancel</button>
            <BusyButton className="primary-button" busy={busy} busyText="Processing…">{step === 'confirm' ? `Pay ${peso(amount)}` : 'Continue'}</BusyButton>
          </>}
          {step === 'result' && !result.ok && <button type="button" className="secondary-button" onClick={startAgain}>Try again</button>}
          {step === 'result' && <button type="button" className="primary-button" onClick={onClose}>{result.ok ? 'Done' : 'Close'}</button>}
        </div>
      </form>
    </dialog>
  );
}
