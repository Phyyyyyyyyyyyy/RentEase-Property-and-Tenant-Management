
import { Link } from 'react-router';
import AuthLayout from './AuthLayout';
import Icon from '../shared/components/Icon';
import { BusyButton, Field, FormErrors, Messages } from '../shared/components/ui';
import { useAuth } from '../shared/context/AuthContext';
import { useFlash } from '../shared/context/FlashContext';
import { useForm } from '../shared/hooks/useForm';
import { api } from '../shared/lib/api';
import { LOGIN_TAGLINES, useRandomPick } from './authTaglines';

export default function Login() {
  const tagline = useRandomPick(LOGIN_TAGLINES);
  const { setUser } = useAuth();
  const { flash } = useFlash();
  const form = useForm({ username: '', password: '' });

  const onSubmit = (e) => {
    e.preventDefault();
    form.submit(async (values) => {
      const data = await api('/auth/login/', { method: 'POST', body: values });
      flash('success', data.message);
      setUser(data.user);
    });
  };

  return (
    <AuthLayout title="Sign in" description="Sign in to RentEase to manage your properties, rental applications, leases and rent payments." visual={(
      <div className="auth-copy">
        <h1>{tagline.title}</h1>
        <p>{tagline.body}</p>
      </div>
    )}>
      <form className="auth-card" onSubmit={onSubmit} noValidate>
        <div className="auth-card-heading">
          <h2>Sign in</h2>
          <p>Use your username or email address.</p>
        </div>
        <Messages />
        <FormErrors errors={form.errors} />
        <Field label="Username or email" error={form.errors.username}>
          <input {...form.bind('username')} autoFocus autoComplete="username" placeholder="username or name@example.com" />
        </Field>
        <Field label="Password" error={form.errors.password}>
          <input {...form.bind('password')} type="password" autoComplete="current-password" placeholder="Enter your password" />
        </Field>
        <BusyButton className="primary-button full" busy={form.busy} busyText="Signing in…">
          Sign in <Icon name="arrow" size={18} />
        </BusyButton>
        <p className="auth-switch">Have a referral code? <Link to="/register">Create an account</Link></p>
      </form>
    </AuthLayout>
  );
}
