import { useId, useState } from 'react'
import type { SearchOptions } from '../../shared/api/search'
import type { MatchType, RankedPlace, Weights } from '../../shared/api/types'
import { formatInput, formatNumber, formatScore } from '../../shared/lib/format'
import { parseDecimal } from '../../shared/lib/numbers'
import { keyOf, titleOf } from '../../shared/lib/place'
import { Message } from '../../shared/ui/Message'
import { SourceMark } from '../../shared/ui/SourceMark'
import { CodeBlock } from './CodeBlock'
import { useDefaultWeights, useRanking } from './useRanking'
import { explainScore, SIGNALS, signalOf, WEIGHTS, weightProblem, weightSettings, type TriedWeights } from './weights'

const MATCH_LABELS: Record<MatchType, string> = {
  exact: 'Đúng cả tên',
  name: 'Đủ từ trong tên',
  full: 'Đủ từ, tính cả địa chỉ',
  partial: 'Khớp một phần',
}

interface Props {
  text: string
  options: SearchOptions
  tried: TriedWeights
  onTry: (tried: TriedWeights) => void
}

/** Why the results are in this order, and what other weights would change. */
export function ScoringView({ text, options, tried, onTry }: Props) {
  const { response, usualPlaces, error } = useRanking(text, options, tried)
  const [chosen, setChosen] = useState<string | null>(null)
  const selected = response?.results.find((place) => keyOf(place) === chosen) ?? response?.results[0]
  return (
    <div className="scoring-view">
      <WeightPanel tried={tried} onTry={onTry} />
      <section className="panel ranking" aria-label="Bảng điểm">
        {error && <Message tone="error" problem={error} />}
        {!text && <p className="hint">Gửi một câu tìm để xem điểm của từng kết quả.</p>}
        {response?.results.length === 0 && <p className="hint">Không có kết quả nào cho câu tìm này.</p>}
        {response && selected && (
          <>
            <Formula place={selected} weights={response.weights} />
            <RankingTable
              results={response.results}
              usualPlaces={usualPlaces}
              selected={selected}
              onSelect={(place) => setChosen(keyOf(place))}
            />
          </>
        )}
      </section>
    </div>
  )
}

/** The weights of the ranking, to try others than those of the server. */
function WeightPanel({ tried, onTry }: Pick<Props, 'tried' | 'onTry'>) {
  const defaults = useDefaultWeights()
  const id = useId()
  const changed = Object.keys(tried).length > 0
  const settings = weightSettings(tried)

  return (
    <section className="panel weights" aria-labelledby={`${id}-title`}>
      <header>
        <h2 id={`${id}-title`}>Trọng số</h2>
        <button type="button" className="button" aria-disabled={!changed} onClick={() => changed && onTry({})}>
          Về mặc định
        </button>
      </header>
      <p className="hint">Số càng lớn so với các số khác thì tiêu chí đó càng quyết định thứ tự.</p>
      {WEIGHTS.map(({ name, key, label, help, slider }) => {
        const standard = defaults ? formatInput(defaults[key]) : ''
        const typed = tried[name] ?? standard
        const problem = tried[name] === undefined ? '' : weightProblem(name, tried[name])
        const fieldId = `${id}-${name}`
        const change = (value: string) => {
          const { [name]: _, ...others }: TriedWeights = tried
          // The value of the server is not an own one.
          onTry(value === standard ? others : { ...others, [name]: value })
        }
        return (
          <div key={name} className="weight">
            <label htmlFor={fieldId}>{label}</label>
            <input
              type="range"
              aria-label={`${label}, thanh kéo`}
              {...slider}
              disabled={!defaults}
              value={Math.min(parseDecimal(typed) ?? 0, slider.max)}
              onChange={(event) => change(formatInput(Number(event.target.value)))}
            />
            {/* Text, so that a wrong value can be pointed out instead of being read as empty. */}
            <input
              id={fieldId}
              className="input"
              type="text"
              inputMode="decimal"
              autoComplete="off"
              disabled={!defaults}
              value={typed}
              aria-invalid={problem !== ''}
              aria-describedby={`${fieldId}-help`}
              onChange={(event) => change(event.target.value)}
              // An empty field means the value of the server.
              onBlur={() => typed.trim() === '' && change(standard)}
            />
            {/* The message stands over the room of the explanation, so that nothing below it moves. */}
            <div id={`${fieldId}-help`} className="weight-help">
              <p className="hint">{help}</p>
              {problem && (
                <p className="field-error" role="alert">
                  {problem}
                </p>
              )}
            </div>
          </div>
        )
      })}
      <p className="hint">Kéo thử một thanh: chỉ trang này đổi, ứng dụng đang chạy không bị ảnh hưởng.</p>
      <details className="more-detail">
        <summary>Dùng các trọng số này cho máy chủ</summary>
        {settings ? (
          <>
            <p>Thêm vào file .env của máy chủ rồi khởi động lại:</p>
            <CodeBlock title="Cấu hình" code={settings} />
          </>
        ) : (
          <p>Bạn chưa đổi trọng số nào.</p>
        )}
      </details>
    </section>
  )
}

/** The score formula filled in with the numbers of one result. */
function Formula({ place, weights }: { place: RankedPlace; weights: Weights }) {
  const { parts, sum, totalWeight } = explainScore(place, weights)
  return (
    <div className="formula">
      <h2>{titleOf(place)}</h2>
      <p>
        Nhóm <strong>{MATCH_LABELS[place.match]}</strong>, điểm <strong>{formatScore(place.score)}</strong>
      </p>
      <p className="number">
        ({parts.map(({ value, weight }) => `${formatScore(value)} × ${formatScore(weight)}`).join(' + ')}) ÷{' '}
        {formatScore(totalWeight)} = {formatScore(totalWeight ? sum / totalWeight : 0)}
      </p>
      <details className="more-detail">
        <summary>Cách xếp thứ tự</summary>
        <p>Nhóm Đúng cả tên và Đủ từ trong tên đứng trước, rồi đến nơi cần cả địa chỉ, cuối cùng là khớp một phần.</p>
        <p>Trong mỗi nhóm, điểm cao đứng trên. Điểm = tổng của giá trị × trọng số, chia cho tổng trọng số.</p>
        <p>Tiêu chí không có giá trị (dấu –) không tính vào cả hai tổng.</p>
        <p>Gần vị trí = 1 ÷ (1 + khoảng cách ÷ {formatNumber(weights.half_distance_km)} km).</p>
        <p>VietMap không gửi điểm. Máy chủ chấm kết quả của VietMap từ tên, địa chỉ và khoảng cách.</p>
      </details>
    </div>
  )
}

interface TableProps {
  results: RankedPlace[]
  /** The same places in the order of the usual weights, empty when it is not known. */
  usualPlaces: string[]
  selected: RankedPlace
  onSelect: (place: RankedPlace) => void
}

function RankingTable({ results, usualPlaces, selected, onSelect }: TableProps) {
  return (
    <div className="table-scroll" tabIndex={0} role="region" aria-label="Điểm của từng kết quả">
      <table>
        <thead>
          <tr>
            <th scope="col">Hạng</th>
            <th scope="col">Kết quả</th>
            {SIGNALS.map(({ key, label }) => (
              <th key={key} scope="col" className="number">
                {label}
              </th>
            ))}
            <th scope="col" className="number">
              Điểm
            </th>
          </tr>
        </thead>
        <tbody>
          {results.map((place, index) => (
            <tr key={index} className={place.source} aria-selected={place === selected} onClick={() => onSelect(place)}>
              <td className="number">
                {index + 1} <Move from={usualPlaces.indexOf(keyOf(place))} to={index} />
              </td>
              <td>
                <button type="button" className="link" onClick={() => onSelect(place)}>
                  {titleOf(place)}
                </button>
                <SourceMark source={place.source} />
              </td>
              {SIGNALS.map(({ key }) => {
                const value = signalOf(place, key)
                return (
                  <td key={key} className="number">
                    {value === null ? '–' : formatScore(value)}
                  </td>
                )
              })}
              <td className="number">
                <strong>{formatScore(place.score)}</strong>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** How many ranks a result went up or down against the usual weights. */
function Move({ from, to }: { from: number; to: number }) {
  if (from < 0 || from === to) return null
  const up = from > to
  return (
    <span className={up ? 'move up' : 'move'}>
      <span className="visually-hidden">{up ? 'lên' : 'xuống'}</span>
      <span aria-hidden="true">{up ? '↑' : '↓'}</span>
      {Math.abs(from - to)}
    </span>
  )
}
