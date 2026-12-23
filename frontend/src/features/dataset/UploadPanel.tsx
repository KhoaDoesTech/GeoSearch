import { useEffect, useId, useRef } from 'react'
import { formatFileSize } from '../../shared/lib/format'
import { Icon } from '../../shared/ui/Icon'
import { FileButton } from './FileButton'
import { MODES } from './messages'
import type { Dataset } from './useDataset'

/** Loads a file as soon as it is chosen or dropped. One that deletes places has to be confirmed first. */
export function UploadPanel({ dataset, dragging }: { dataset: Dataset; dragging: boolean }) {
  const { status, file, mode, setMode, replacing, maxBytes, changing, chooseFile, receive, upload } = dataset
  const chooser = useRef<HTMLButtonElement>(null)
  const sender = useRef<HTMLButtonElement>(null)
  const name = useId()

  // The button that was pressed goes away with the choice and with its end, so the next step takes the focus.
  const hadFile = useRef(file !== null)
  useEffect(() => {
    if (file) sender.current?.focus()
    else if (hadFile.current && document.activeElement === document.body) chooser.current?.focus()
    hadFile.current = file !== null
  }, [file])

  return (
    <section className="panel" aria-labelledby={`${name}-title`}>
      <h2 id={`${name}-title`}>Nạp từ file</h2>
      <fieldset className="modes">
        <legend>File này dùng để làm gì?</legend>
        {MODES.map(({ mode: value, label, description }) => (
          <label key={value}>
            <input type="radio" name={name} checked={mode === value} onChange={() => setMode(value)} />
            <span>
              <strong>{label}</strong>
              <span>{description}</span>
            </span>
          </label>
        ))}
      </fieldset>

      {file ? (
        <div className="chosen-file">
          <p>
            <strong>{file.name}</strong>
            <span>{formatFileSize(file.size)}</span>
          </p>
          {replacing && (
            <p className="field-error">
              Các địa điểm đã nạp hoặc thêm trước đây sẽ bị xoá và không lấy lại được.
              {status && status.files.length > 0 && ' Địa điểm đọc từ file trên máy chủ vẫn được giữ.'}
            </p>
          )}
          <div className="message-actions">
            <button
              ref={sender}
              type="button"
              className={replacing ? 'button danger' : 'button primary'}
              // Not disabled, so that it keeps the focus while the file is sent.
              aria-disabled={changing}
              aria-busy={changing}
              onClick={() => !changing && upload(file, mode)}
            >
              {changing && <span className="spinner" />}
              {replacing ? 'Xoá và thay bằng file này' : 'Nạp file này'}
            </button>
            <button
              type="button"
              className="button"
              disabled={changing}
              onClick={() => chooseFile(null)}
            >
              Bỏ file
            </button>
          </div>
        </div>
      ) : (
        <div className={dragging ? 'drop-zone dragging' : 'drop-zone'}>
          <Icon name="upload" />
          <p>
            <strong>{dragging ? 'Thả file ra để nạp' : 'Kéo file vào đây hoặc chọn file'}</strong>
            <span>
              .xlsx, .csv (UTF-8) hoặc .json, tối đa {formatFileSize(maxBytes)}
            </span>
          </p>
          <FileButton ref={chooser} label="Chọn file" disabled={changing} onFile={receive} />
        </div>
      )}
    </section>
  )
}
