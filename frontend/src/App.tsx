
import { useEffect, useState } from 'react'
import { apiGet } from './lib/api-client'
import './App.css'

interface HealthResponse {
  service: string
  status: string
}

type ConnectionState = 'checking' | 'online' | 'offline'

function App() {
  const [connection, setConnection] =
    useState<ConnectionState>('checking')

  const [health, setHealth] = useState<HealthResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [retryCount, setRetryCount] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    async function checkBackend() {
      setConnection('checking')
      setError(null)

      try {
        const data = await apiGet<HealthResponse>(
      '/api/v1/health',
      controller.signal,
      )

        if (data.status !== 'UP') {
          throw new Error('Backend health check did not return UP')
        }

        setHealth(data)
        setConnection('online')
      } catch (err) {
        if (err instanceof Error && err.name === 'AbortError') {
          return
        }

        setConnection('offline')
        setError(
          err instanceof Error ? err.message : 'Unknown connection error',
        )
      }
    }

    void checkBackend()

    return () => controller.abort()
  }, [retryCount])

  const retryConnection = () => {
    setRetryCount((count) => count + 1)
  }

  return (
    <main className="app-shell">
      <header className="topbar">
        <div className="brand">
          <div className="brand-mark">LF</div>
          <div>
            <h1>LeadFlow AI</h1>
            <p>Autonomous WhatsApp Sales Automation</p>
          </div>
        </div>

        <span className="environment-label">LOCAL DEVELOPMENT</span>
      </header>

      <section className="content">
        <div className="intro">
          <span className="eyebrow">SYSTEM OVERVIEW</span>
          <h2>Application Health</h2>
          <p>
            Verify that the LeadFlow frontend can communicate with
            its Spring Boot backend.
          </p>
        </div>

        <section className="health-card" aria-live="polite">
          <div className="card-heading">
            <div>
              <span className="eyebrow">BACKEND SERVICE</span>
              <h3>LeadFlow API</h3>
            </div>

            <span className={`status-badge ${connection}`}>
              <span className="status-dot" />
              {connection.toUpperCase()}
            </span>
          </div>

          <div className="service-details">
            <div className="detail-row">
              <span>Service name</span>
              <strong>{health?.service ?? 'leadflow-api'}</strong>
            </div>

            <div className="detail-row">
              <span>Endpoint</span>
              <strong>/api/v1/health</strong>
            </div>

            <div className="detail-row">
              <span>Connection</span>
              <strong>
                {connection === 'online'
                  ? 'Connected'
                  : connection === 'checking'
                    ? 'Checking...'
                    : 'Unavailable'}
              </strong>
            </div>
          </div>

          {connection === 'offline' && error && (
            <p className="error-message" role="alert">
              {error}
            </p>
          )}

          <button
            className="retry-button"
            type="button"
            onClick={retryConnection}
            disabled={connection === 'checking'}
          >
            {connection === 'checking' ? 'Checking...' : 'Check connection again'}
          </button>
        </section>

        <p className="footer-note">
          LeadFlow AI · Development environment
        </p>
      </section>
    </main>
  )
}

export default App
