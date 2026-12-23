import { useEffect, useId, useState, type FormEvent } from 'react'
import type { DatasetChange } from '../../shared/api/types'
import { formatNumber } from '../../shared/lib/format'
import { Icon } from '../../shared/ui/Icon'
import { MoreDetail } from '../../shared/ui/Message'
import { explainSkipped } from './messages'
import type { DatasetNotice } from './useDataset'

const SUCCESS_TIME_MS = 8_000

interface Props {
  notice: DatasetNotice
  onDismiss: () => void
  /** Whether good news goes away by itself, which it does where it covers something. */
  brief?: boolean
}

/** What happened to a change of the data, with what the user can do about it: answer a question or give the key. */
export function ChangeNotice({ notice, onDismiss, brief }: Props) {
  const { state, message, detail, change, advice, actions, retry } = notice

  useEffect(() => {
    if (!brief || state !== 'done' || change?.skipped) return
    const timer = setTimeout(onDismiss, SUCCESS_TIME_MS)
    return () => clearTimeout(timer)
  }, [brief, state, change, onDismiss])

  return (
    <div className={`change-notice ${state}`} role={state === 'failed' ? 'alert' : 'status'}>
      <span className="change-state" aria-hidden="true">
        {state === 'pending' ? <span className="spinner" /> : <Icon name={state === 'done' ? 'check' : 'warning'} />}
      </span>
      <div className="message-body">
        <p>{message}</p>
        {detail && <MoreDetail detail={detail} />}
        {change && change.skipped > 0 && <SkippedRows change={change} advice={advice} />}
        {actions && (
          <div className="message-actions">
            {actions.map(({ label, danger, run }) => (
              <button key={label} type="button" className={danger ? 'button danger' : 'button'} onClick={run}>
                {label}
              </button>
            ))}
          </div>
        )}
        {!brief && state === 'done' && change && change.places > 0 && (
          <div className="message-actions">
            <a className="button" href="#tim-kiem">
              <Icon name="search" />
              Tìm thử
            </a>
          </div>
        )}
        {retry && <KeyForm onSend={retry} />}
      </div>
      {state !== 'pending' && (
        <button type="button" className="button plain square" aria-label="Đóng thông báo" onClick={onDismiss}>
          <Icon name="close" />
        </button>
      )}
    </div>
  )
}

/** The key stays in the memory of the page only, so it is asked for again after a reload. */
function KeyForm({ onSend }: { onSend: (key: string) => void }) {
  const id = useId()
  const [key, setKey] = useState('')
  return (
    <form
      className="field"
      onSubmit={(event: FormEvent) => {
        event.preventDefault()
        if (key) onSend(key)
      }}
    >
      <label htmlFor={id}>Khoá quản trị</label>
      <div className="joined">
        <input
          id={id}
          className="input"
          type="password"
          autoComplete="off"
          autoFocus
          aria-describedby={`${id}-help`}
          value={key}
          onChange={(event) => setKey(event.target.value)}
        />
        <button type="submit" className="button primary" disabled={!key}>
          Tiếp tục
        </button>
      </div>
      <p id={`${id}-help`} className="hint">
        Người quản trị máy chủ có khoá này. Trang chỉ nhớ khoá đến khi bạn đóng hoặc tải lại.
      </p>
    </form>
  )
}

/** Why rows of a file are missing. The server only sends the first of them. */
function SkippedRows({ change, advice }: { change: DatasetChange; advice?: string }) {
  const { skipped, skipped_rows: rows } = change
  const unlisted = skipped - rows.length
  return (
    <details className="skipped" open>
      <summary>{formatNumber(skipped)} dòng bị bỏ qua</summary>
      <div className="skipped-rows" tabIndex={0} role="region" aria-label="Các dòng bị bỏ qua">
        <table>
          <thead>
            <tr>
              <th scope="col">Dòng</th>
              <th scope="col">Vì sao</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(({ row, reason }, i) => (
              <tr key={i}>
                <td>{row > 0 ? formatNumber(row) : 'Cả file'}</td>
                <td>{explainSkipped(reason)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="hint">
        {unlisted > 0 && `Còn ${formatNumber(unlisted)} dòng nữa. `}
        {advice}
      </p>
    </details>
  )
}
