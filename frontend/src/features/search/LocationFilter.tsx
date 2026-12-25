import { useId, useState, type FormEvent, type Ref } from 'react'
import { parsePoint } from '../../shared/lib/numbers'
import { Icon } from '../../shared/ui/Icon'
import { Popover } from '../../shared/ui/Popover'
import { useGeolocation } from './useGeolocation'

interface Props {
  /** "lat,lng", empty for none. */
  focus: string
  onChoose: (focus: string) => void
}

export function LocationFilter({ focus, onChoose }: Props) {
  return (
    <Popover icon="locate" label={focus ? `Gần ${focus}` : 'Gần vị trí'} title="Gần vị trí" active={focus !== ''}>
      {(close) => (
        <LocationForm
          focus={focus}
          onChoose={(chosen) => {
            onChoose(chosen)
            close()
          }}
        />
      )}
    </Popover>
  )
}

export const TYPED_LOCATION = 'location'

export function LocationForm({ focus, onChoose, ref }: Props & { ref?: Ref<HTMLFormElement> }) {
  const id = useId()
  const [typed, setTyped] = useState(focus)
  const [invalid, setInvalid] = useState(false)
  const { locate, locating, error, cancel } = useGeolocation(onChoose)

  function apply(event: FormEvent) {
    event.preventDefault()
    const point = parsePoint(typed)
    if (point) onChoose(point)
    else setInvalid(true)
  }

  return (
    <div className="fields">
      <p className="hint">Nơi gần vị trí này được xếp cao hơn, và mỗi kết quả có thêm khoảng cách.</p>
      <button type="button" className="button wide" disabled={locating} onClick={locate}>
        {locating ? <span className="spinner" /> : <Icon name="locate" />}
        Dùng vị trí của tôi
      </button>
      {error && (
        <p className="field-error" role="alert">
          {error}
        </p>
      )}
      <form ref={ref} className="field" onSubmit={apply}>
        <label htmlFor={id}>Hoặc nhập vĩ độ, kinh độ</label>
        <div className="joined">
          <input
            id={id}
            name={TYPED_LOCATION}
            className="input"
            placeholder="21.0285,105.8542"
            autoComplete="off"
            value={typed}
            aria-invalid={invalid}
            aria-describedby={invalid ? `${id}-problem` : undefined}
            onChange={(event) => {
              cancel()
              setInvalid(false)
              setTyped(event.target.value)
            }}
          />
          <button type="submit" className="button">
            Áp dụng
          </button>
        </div>
        {invalid && (
          <p id={`${id}-problem`} className="field-error" role="alert">
            Chưa đúng dạng. Ví dụ: 21.0285,105.8542
          </p>
        )}
      </form>
      {focus && (
        <button type="button" className="button wide" onClick={() => onChoose('')}>
          Bỏ vị trí
        </button>
      )}
    </div>
  )
}
