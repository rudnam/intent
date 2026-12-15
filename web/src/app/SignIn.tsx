const REASONS: Record<string, string> = {
  expired: 'That sign-in took too long. Try again.',
  cancelled: 'Sign-in was cancelled.',
  failed: "Google sign-in didn't work. Try again.",
  not_allowed: "This Google account can't use Intent.",
};

export function SignIn() {
  const error = REASONS[new URLSearchParams(location.search).get('signin_error') ?? ''];
  // Coming back from Google to the page that sent you (e.g. Connect).
  const next = location.pathname + location.search;
  if (!error && next !== '/app/') sessionStorage.setItem('after-signin', next);
  return (
    <main className="signin enter">
      <h1>Intent</h1>
      <a className="google" href="/api/auth/google">
        <svg width="18" height="18" viewBox="0 0 18 18" aria-hidden="true">
          <path d="M17.6 9.2c0-.6-.1-1.2-.2-1.7H9v3.3h4.8a4.1 4.1 0 0 1-1.8 2.7v2.2h2.9c1.7-1.6 2.7-3.9 2.7-6.5z" fill="#4285F4" />
          <path d="M9 18c2.4 0 4.5-.8 5.9-2.2l-2.9-2.2c-.8.5-1.8.9-3 .9-2.3 0-4.3-1.6-5-3.7H1v2.3A9 9 0 0 0 9 18z" fill="#34A853" />
          <path d="M4 10.8a5.4 5.4 0 0 1 0-3.5V5H1a9 9 0 0 0 0 8.1l3-2.3z" fill="#FBBC05" />
          <path d="M9 3.6c1.3 0 2.5.5 3.4 1.3l2.6-2.6A9 9 0 0 0 1 5l3 2.3c.7-2.1 2.7-3.7 5-3.7z" fill="#EA4335" />
        </svg>
        Sign in with Google
      </a>
      {error && <p className="error">{error}</p>}
    </main>
  );
}
