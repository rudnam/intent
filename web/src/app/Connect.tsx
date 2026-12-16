import { useEffect, useState } from 'react';
import { api } from './api.ts';
import { w } from './words.ts';

/** Where an MCP client (a Claude connector) asks to connect. */
export function Connect() {
  const q = location.search.slice(1);
  const params = new URLSearchParams(q);
  const [client, setClient] = useState<{ client_name: string; redirect_host: string } | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api.describeClient(q).then(setClient, (e) => setError(e.message));
  }, [q]);

  const decide = async (allow: boolean) => {
    setBusy(true);
    try {
      const r = await api.decideClient({
        client_id: params.get('client_id'),
        redirect_uri: params.get('redirect_uri'),
        code_challenge: params.get('code_challenge'),
        state: params.get('state') ?? '',
        allow,
      });
      location.assign(r.redirect_to);
    } catch (e) {
      setError((e as Error).message);
      setBusy(false);
    }
  };

  return (
    <main className="signin enter">
      {error ? (
        <p className="error">{error}</p>
      ) : client ? (
        <div className="connect">
          <h1>{w.connect(client.client_name)}</h1>
          <p className="dim">{w.connectBody(client.redirect_host)}</p>
          <div className="buttons">
            <button className="primary" disabled={busy} onClick={() => decide(true)}>
              {w.allow}
            </button>
            <button disabled={busy} onClick={() => decide(false)}>
              {w.deny}
            </button>
          </div>
        </div>
      ) : null}
    </main>
  );
}
