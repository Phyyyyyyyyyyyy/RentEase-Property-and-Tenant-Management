import { useRef, useState } from 'react';
import Icon from '../shared/components/Icon';
import { AiDisclaimer, Spinner } from '../shared/components/ui';
import { useAssistantEnabled } from '../shared/hooks/useAssistantEnabled';
import { api, toFormData } from '../shared/lib/api';

/**
 * "Read receipt (AI)" on the owner's record-payment form: reads a receipt screenshot (GCash,
 * Maya, bank) and fills in the amount, reference number, date, method and note. It only fills
 * the form; the owner checks it and clicks Record payment as usual. Hidden when the AI is off.
 */
export default function ReceiptReader({ tenancyId, onFill }) {
  const enabled = useAssistantEnabled();
  const inputRef = useRef(null);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null); // { warnings } after a read
  const [error, setError] = useState('');

  if (!enabled) return null;

  const onChoose = async (e) => {
    const file = e.target.files[0];
    e.target.value = ''; // the same file can be chosen again
    if (!file || busy) return;
    setBusy(true);
    setError('');
    setResult(null);
    try {
      const data = await api(`/assistant/receipt/${tenancyId}/`, { method: 'POST', body: toFormData({ proof: file }) });
      const filled = Object.fromEntries(Object.entries(data.fields || {}).filter(([, v]) => v !== ''));
      onFill(filled);
      setResult({ warnings: data.warnings || [], filled: Object.keys(filled).length > 0 });
    } catch (err) {
      setError(err.data?.errors?.proof?.[0] || err.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="grid gap-2">
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" className="ai-button" disabled={busy} onClick={() => inputRef.current?.click()}>
          {busy ? <Spinner /> : <Icon name="sparkle" size={15} />}
          {busy ? 'Reading receipt…' : 'Read receipt (AI)'}
        </button>
        <span className="text-xs text-slate-500">Optional: fill this in from a receipt screenshot.</span>
        <input ref={inputRef} type="file" accept="image/jpeg,image/png,image/webp" hidden onChange={onChoose} />
      </div>
      {error && <p className="field-error m-0">{error}</p>}
      {result && (
        <>
          {result.warnings.length > 0 ? (
            <div className="ai-notes">
              <strong>Check these:</strong>
              <ul>{result.warnings.map((w) => <li key={w}>{w}</li>)}</ul>
            </div>
          ) : (
            <p className="ai-notes ok">Filled in from the receipt.</p>
          )}
          {result.filled && (
            <AiDisclaimer>Compare the amount, date and reference number with the receipt before recording.</AiDisclaimer>
          )}
        </>
      )}
    </div>
  );
}
