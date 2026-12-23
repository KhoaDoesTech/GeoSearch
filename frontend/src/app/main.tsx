import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { ErrorBoundary } from '../shared/ui/ErrorBoundary'
import '../shared/fonts/fonts.css'
import '../shared/styles/tokens.css'
import '../shared/styles/base.css'
import '../shared/styles/controls.css'
import '../shared/styles/surfaces.css'
import App from './App'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ErrorBoundary>
      <App />
    </ErrorBoundary>
  </StrictMode>,
)
