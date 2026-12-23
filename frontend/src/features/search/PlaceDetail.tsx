import { useState, type ReactNode } from 'react'
import type { DisplayType } from '../../shared/api/search'
import type { Place } from '../../shared/api/types'
import { formatDistance } from '../../shared/lib/format'
import { otherColumns, titleOf } from '../../shared/lib/place'
import { CopyButton } from '../../shared/ui/CopyButton'
import { Icon } from '../../shared/ui/Icon'
import { SourceMark } from '../../shared/ui/SourceMark'
import { addressLines, areaNote } from './address'

interface Props {
  place: Place
  /** How the addresses of the results are written. */
  displayType: DisplayType
  onDisplayType: (displayType: DisplayType) => void
  /** Whether the data is being changed right now. */
  changing: boolean
  onEdit: () => void
  onRemove: () => void
}

/** Everything known about a place, with what is copied most often on top. */
export function PlaceDetail({ place, displayType, onDisplayType, changing, onEdit, onRemove }: Props) {
  const { point, distance, source, ref_id: refId, entry_points: entryPoints } = place
  const both = displayType === '5' || displayType === '6'
  const columns = otherColumns(place)
  return (
    <article className="detail">
      <header className={`card ${source}`}>
        <div>
          <h2>{titleOf(place)}</h2>
          <p className="detail-meta">
            <SourceMark source={source} />
            {place.id !== null && <span>Mã {place.id}</span>}
            {distance !== null && <span>Cách vị trí đã chọn {formatDistance(distance)}</span>}
          </p>
        </div>
        {place.id !== null && <Actions disabled={changing} onEdit={onEdit} onRemove={onRemove} />}
      </header>

      <dl className="facts">
        {addressLines(place).map(({ label, address }) => (
          <Fact key={label} label={label} copy={address} what={label.toLowerCase()}>
            {address}
          </Fact>
        ))}
        {point ? (
          <Fact label="Toạ độ" copy={point} what="toạ độ">
            <span className="number">{point}</span>
          </Fact>
        ) : (
          <Fact label="Toạ độ">
            <span className="muted">VietMap không gửi toạ độ kèm kết quả tìm.</span>
          </Fact>
        )}
        <Fact label="Khu vực">
          <p>{areaNote(place, both)}</p>
          {place.boundaries.length > 0 && (
            <button type="button" className="link" onClick={() => onDisplayType(both ? '3' : '5')}>
              {both ? 'Chỉ hiện một địa chỉ' : 'Hiện cả địa chỉ mới và cũ'}
            </button>
          )}
        </Fact>
        {entryPoints.length > 0 && <Fact label="Lối vào">{entryPoints.map(({ name }) => name).join(', ')}</Fact>}
        {refId && (
          <Fact label="Mã VietMap" copy={refId} what="mã VietMap">
            <span className="code-text">{refId}</span>
          </Fact>
        )}
      </dl>

      {columns.length > 0 && (
        <section className="columns">
          <h3>Cột khác trong file</h3>
          <dl>
            {columns.map(([column, value]) => (
              <div key={column}>
                <dt>{column}</dt>
                <dd>{value || <span className="muted">Trống</span>}</dd>
              </div>
            ))}
          </dl>
        </section>
      )}
    </article>
  )
}

interface FactProps {
  label: string
  /** The text of the copy button, without one there is none. */
  copy?: string
  what?: string
  children: ReactNode
}

function Fact({ label, copy, what, children }: FactProps) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{children}</dd>
      {copy && (
        <dd className="fact-action">
          <CopyButton text={copy} what={what} />
        </dd>
      )}
    </div>
  )
}

/** Changing a place of the user's own data. Removing asks once more, in the same place. */
function Actions({ disabled, onEdit, onRemove }: { disabled: boolean; onEdit: () => void; onRemove: () => void }) {
  const [question, setQuestion] = useState<'unasked' | 'open' | 'answered'>('unasked')
  if (question === 'open') {
    return (
      <div className="detail-actions question">
        <p>Xoá hẳn địa điểm này? Bạn sẽ không lấy lại được.</p>
        <button
          type="button"
          className="button danger"
          onClick={() => {
            setQuestion('answered')
            onRemove()
          }}
        >
          Xoá địa điểm
        </button>
        <button type="button" className="button" autoFocus onClick={() => setQuestion('answered')}>
          Giữ lại
        </button>
      </div>
    )
  }
  return (
    <div className="detail-actions">
      <button type="button" className="button" aria-disabled={disabled} onClick={() => !disabled && onEdit()}>
        <Icon name="edit" />
        Sửa
      </button>
      <button
        type="button"
        className="button"
        // Takes the focus back from the question.
        autoFocus={question === 'answered'}
        // Not disabled, which would lose the focus.
        aria-disabled={disabled}
        onClick={() => !disabled && setQuestion('open')}
      >
        <Icon name="trash" />
        Xoá
      </button>
    </div>
  )
}
