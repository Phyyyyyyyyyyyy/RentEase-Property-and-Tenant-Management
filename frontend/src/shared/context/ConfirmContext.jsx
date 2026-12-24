import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router';
import Icon from '../components/Icon';

const ConfirmContext = createContext(null);

/**
 * "Are you sure?" questions in RentEase's own window, instead of the browser's confirm() pop-up.
 *
 *   const ask = useConfirm();
 *   if (!(await ask({ title: 'Delete Unit 201?', action: 'Delete unit', danger: true }))) return;
 *
 * A question is { title, text, details, action, danger, icon }, or just a sentence.
 * `details` is a list of [name, value] rows. `danger` is for things that remove or cancel something.
 * The answer is true only for the action button; Cancel, Esc and leaving the page are all false.
 */
export function ConfirmProvider({ children }) {
  const [question, setQuestion] = useState(null);
  const answerTo = useRef(null);
  const location = useLocation();

  const ask = useCallback((asked) => new Promise((resolve) => {
    if (answerTo.current) { resolve(false); return; } // one question at a time
    answerTo.current = resolve;
    setQuestion(typeof asked === 'string' ? { title: 'Are you sure?', text: asked } : asked);
  }), []);

  const answer = useCallback((yes) => {
    const resolve = answerTo.current;
    answerTo.current = null;
    setQuestion(null);
    resolve?.(yes);
  }, []);

  useEffect(() => { answer(false); }, [location, answer]); // leaving the page

  return (
    <ConfirmContext.Provider value={ask}>
      {children}
      {question && <ConfirmDialog {...question} onAnswer={answer} />}
    </ConfirmContext.Provider>
  );
}

export function useConfirm() {
  return useContext(ConfirmContext);
}

function ConfirmDialog({ title, text, details, action = 'Confirm', danger = false, icon, onAnswer }) {
  const dialog = useRef(null);
  const cancelButton = useRef(null);
  const actionButton = useRef(null);

  useEffect(() => {
    if (!dialog.current.open) dialog.current.showModal();
    (danger ? cancelButton : actionButton).current.focus();
  }, [danger]);

  const finish = (yes) => {
    dialog.current.close(); // gives the focus back to the button that opened this
    onAnswer(yes);
  };
  const choose = (yes) => (event) => {
    if (event.detail > 1) return; // the second half of a double-click on that button
    finish(yes);
  };

  return (
    <dialog ref={dialog} role="alertdialog" aria-labelledby="confirm-title" aria-describedby={text ? 'confirm-text' : undefined}
      onCancel={(event) => { event.preventDefault(); finish(false); }} // Esc
      onClose={() => onAnswer(false)} // the browser closed it by itself
      onKeyDown={(event) => { if (event.repeat && event.key === 'Enter') event.preventDefault(); }} // Enter still held down
      className="confirm-dialog m-auto w-[calc(100%-2rem)] max-w-md rounded-2xl border border-line bg-white p-0 text-slate-700 shadow-2xl backdrop:bg-black/60">
      <div className="grid gap-5 p-6">
        <div className="flex items-start gap-4">
          <span className={`grid size-11 shrink-0 place-items-center rounded-full ${danger ? 'bg-red-50 text-red-700' : 'bg-brand-50 text-brand'}`}>
            <Icon name={icon || (danger ? 'alert' : 'check')} size={22} />
          </span>
          <div className="grid min-w-0 gap-1.5 pt-0.5">
            <h2 id="confirm-title" className="m-0 break-words text-lg font-bold text-slate-900">{title}</h2>
            {text && <p id="confirm-text" className="m-0 break-words text-sm leading-relaxed text-slate-600">{text}</p>}
          </div>
        </div>

        {details && <dl className="m-0 grid gap-2 rounded-xl bg-slate-50 p-4 text-sm">
          {details.map(([name, value]) => (
            <div key={name} className="flex justify-between gap-4">
              <dt className="text-slate-500">{name}</dt>
              <dd className="m-0 min-w-0 break-words text-right font-semibold text-slate-900">{value}</dd>
            </div>
          ))}
        </dl>}

        <div className="flex flex-wrap justify-end gap-3">
          <button ref={cancelButton} type="button" className="secondary-button" onClick={choose(false)}>Cancel</button>
          <button ref={actionButton} type="button" className={danger ? 'danger-button' : 'primary-button'} onClick={choose(true)}>{action}</button>
        </div>
      </div>
    </dialog>
  );
}
