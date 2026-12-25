import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { getRows } from '../../shared/api/dataset'
import { hasCode, problemOf, type Problem } from '../../shared/api/errors'
import type { Place, Row } from '../../shared/api/types'
import { titleOf } from '../../shared/lib/place'
import { Icon } from '../../shared/ui/Icon'
import { Message } from '../../shared/ui/Message'
import { Sheet } from '../../shared/ui/Sheet'
import { ChangeNotice } from './ChangeNotice'
import { fieldsOf, isIdColumn, NEW_PLACE, rowOf, type Field } from './fields'
import type { Dataset } from './useDataset'

const HINTS: Record<string, { label: string; placeholder: string; required: boolean }> = {
  Id: { label: 'Mã (Id)', placeholder: 'CH-001', required: true },
  Name: { label: 'Tên (Name)', placeholder: 'Cửa hàng Lê Lợi', required: true },
  Address: { label: 'Địa chỉ (Address)', placeholder: '1 Lê Lợi, Phường Sài Gòn, TP.HCM', required: false },
  Point: { label: 'Toạ độ (Point): vĩ độ,kinh độ', placeholder: '10.7731,106.7031', required: true },
}

interface Props {
  /** The place to change, null for a new one. */
  place: Place | null
  dataset: Dataset
  onClose: () => void
}

/** Why a new place cannot have this Id, null when no place has it. */
async function idProblem(id: string): Promise<Problem | null> {
  try {
    await getRows(id)
    return { message: `Mã ${id} đã được dùng. Hãy chọn mã khác, hoặc tìm địa điểm đó để sửa.` }
  } catch (cause) {
    return hasCode(cause, 'NOT_FOUND') ? null : problemOf(cause)
  }
}

export function PlaceEditor({ place, dataset, onClose }: Props) {
  const formId = useId()
  const [fields, setFields] = useState<Field[]>(place ? [] : NEW_PLACE)
  /** The rows of the other names of the same place, which are sent along because all rows are replaced together. */
  const [otherRows, setOtherRows] = useState<Row[]>([])
  const [problem, setProblem] = useState<Problem | null>(null)
  const [invalid, setInvalid] = useState<number | null>(null)
  const [loading, setLoading] = useState(place !== null)
  const [checkingId, setCheckingId] = useState(false)
  const { notice, changing, save, dismiss } = dataset
  /** What is typed while it is on its way would be lost without a word. */
  const busy = changing || checkingId
  const closed = useRef(false)

  useEffect(() => {
    closed.current = false
    return () => {
      closed.current = true
    }
  }, [])

  const id = place?.id
  const payload = place?.payload
  useEffect(() => {
    if (!id) return
    let stale = false
    getRows(id)
      .then(
        (rows) => {
          if (stale) return
          const chosen = Math.max(0, rows.findIndex((row) => JSON.stringify(row) === JSON.stringify(payload)))
          setOtherRows(rows.filter((_, i) => i !== chosen))
          setFields(fieldsOf(rows[chosen]))
        },
        (cause: unknown) => !stale && setProblem(problemOf(cause)),
      )
      .finally(() => !stale && setLoading(false))
    return () => {
      stale = true
    }
  }, [id, payload])

  const fieldId = (index: number) => `${formId}-${index}`
  // Focused after it is marked, so that a screen reader says both.
  useEffect(() => {
    if (invalid !== null) document.getElementById(`${formId}-${invalid}`)?.focus()
  }, [formId, invalid])

  /** A failed change would be sent again as it was when the key is given, without what is changed now. */
  function changed() {
    setProblem(null)
    setInvalid(null)
    if (notice?.state === 'failed') dismiss()
  }

  const update = (index: number, change: Partial<Field>) =>
    setFields((current) => current.map((field, i) => (i === index ? { ...field, ...change } : field)))

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    const result = rowOf(fields)
    if ('problem' in result) {
      setProblem({ message: result.problem })
      return setInvalid(result.field)
    }
    setProblem(null)
    const { row } = result
    if (!place) {
      // Saving would replace a place that has this Id already.
      setCheckingId(true)
      const taken = await idProblem(row.Id)
      if (closed.current) return
      setCheckingId(false)
      if (taken) {
        setProblem(taken)
        return setInvalid(fields.findIndex(({ column }) => isIdColumn(column)))
      }
    }
    save([row, ...otherRows], place ? titleOf(place) : row.Name, onClose)
  }

  return (
    <Sheet
      title={place ? 'Sửa địa điểm' : 'Thêm một địa điểm'}
      onClose={onClose}
      notice={
        problem ? (
          <Message tone="error" problem={problem} />
        ) : (
          notice && notice.state !== 'done' && <ChangeNotice key={notice.id} notice={notice} onDismiss={dismiss} />
        )
      }
      footer={
        <>
          <button type="button" className="button" onClick={onClose}>
            Huỷ
          </button>
          <button
            type="submit"
            form={formId}
            className="button primary"
            disabled={busy || loading || fields.length === 0}
          >
            {place ? 'Lưu thay đổi' : 'Thêm địa điểm'}
          </button>
        </>
      }
    >
      <form
        id={formId}
        className="fields"
        onSubmit={submit}
        onChange={changed}
      >
        {loading && (
          <p className="hint" role="status">
            Đang tải địa điểm…
          </p>
        )}
        {fields.map(({ column, value, added, fixed }, i) =>
          added ? (
            <div key={i} className="added-field">
              <input
                id={fieldId(i)}
                className="input"
                aria-invalid={i === invalid}
                aria-label="Tên cột"
                placeholder="Tên cột"
                autoFocus
                readOnly={busy}
                value={column}
                onChange={(event) => update(i, { column: event.target.value })}
              />
              <input
                className="input"
                aria-label="Giá trị"
                placeholder="Giá trị"
                readOnly={busy}
                value={value}
                onChange={(event) => update(i, { value: event.target.value })}
              />
              <button
                type="button"
                className="button plain square"
                aria-label="Bỏ cột này"
                disabled={busy}
                onClick={() => {
                  setFields(fields.filter((_, other) => other !== i))
                  changed()
                }}
              >
                <Icon name="close" />
              </button>
            </div>
          ) : (
            <label key={i} className="field">
              <span>
                {HINTS[column]?.label ?? column}
                {!place && !HINTS[column]?.required && <span className="muted"> (không bắt buộc)</span>}
                {fixed && <span className="muted"> (không đổi được)</span>}
              </span>
              <input
                id={fieldId(i)}
                className="input"
                aria-invalid={i === invalid}
                value={value}
                placeholder={place ? undefined : HINTS[column]?.placeholder}
                required={!place && HINTS[column]?.required}
                readOnly={fixed || busy}
                autoComplete="off"
                onChange={(event) => update(i, { value: event.target.value })}
              />
            </label>
          ),
        )}
        {fields.length > 0 && (
          <button
            type="button"
            className="button"
            disabled={busy}
            onClick={() => setFields([...fields, { column: '', value: '', added: true }])}
          >
            <Icon name="add" />
            Thêm cột khác
          </button>
        )}
      </form>
    </Sheet>
  )
}
