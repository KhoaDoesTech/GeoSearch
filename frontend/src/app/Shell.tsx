import { useEffect, useRef, type ReactNode } from 'react'
import { Icon } from '../shared/ui/Icon'
import { AREAS, type Area } from './routes'
import './shell.css'

interface Props {
  area: Area
  /** Whether the server does not answer. */
  offline: boolean
  version: string | undefined
  /** Clears the search, so that the name of the page leads to its start. */
  onHome: () => void
  children: ReactNode
}

/** What is around every area: the name, the way to the other areas and the state of the connection. */
export function Shell({ area, offline, version, onHome, children }: Props) {
  const main = useRef<HTMLElement>(null)
  const opened = useRef(area)

  // Another area is a new page for screen readers and starts at its top.
  useEffect(() => {
    const { label } = AREAS.find((known) => known.area === area)!
    document.title = `${label} · GeoSearch`
    if (opened.current === area) return
    opened.current = area
    window.scrollTo(0, 0)
    main.current?.querySelector<HTMLElement>('h1[tabindex]')?.focus({ preventScroll: true })
  }, [area])

  return (
    <>
      <a
        className="skip-link"
        href="#noi-dung"
        onClick={(event) => {
          // The address belongs to the areas.
          event.preventDefault()
          main.current?.focus()
        }}
      >
        Đến nội dung
      </a>
      <header className="masthead">
        <div className="wrap">
          <a className="wordmark" href="#tim-kiem" onClick={onHome}>
            GeoSearch
          </a>
          <nav aria-label="Các mục">
            {AREAS.map(({ area: target, label, icon }) => (
              <a key={target} href={`#${target}`} aria-current={target === area ? 'page' : undefined}>
                <Icon name={icon} />
                {label}
              </a>
            ))}
          </nav>
          <span className="owner">VIETMAP</span>
        </div>
      </header>
      {offline && (
        <div className="page-note" role="status">
          <p>
            <span className="spinner" aria-hidden="true" />
            Mất kết nối với máy chủ GeoSearch. Trang đang tự thử lại.
          </p>
        </div>
      )}
      <main ref={main} tabIndex={-1}>
        {children}
      </main>
      <footer className="site-footer">
        <p className="wrap">GeoSearch{version && ` ${version}`}, sản phẩm của VIETMAP</p>
      </footer>
    </>
  )
}
