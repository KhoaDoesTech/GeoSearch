import { formatNumber } from '../../shared/lib/format'
import type { Dataset } from '../dataset/useDataset'
import { SourceCards } from './SourceCards'
import { useExamples } from './useExamples'

interface Props {
  dataset: Dataset
  vietmap: boolean
  onSearch: (text: string) => void
}

/** Below the empty search field: searches that find something, and what is searched. */
export function StartPanel({ dataset, vietmap, onSearch }: Props) {
  const { status } = dataset
  const examples = useExamples(status && status.places > 0 ? (status.updated_at ?? '') : null)
  return (
    <div className="start wrap">
      {status?.places !== 0 && (
        <section aria-labelledby="start-examples">
          <h2 id="start-examples">Tìm thử trong dữ liệu của bạn</h2>
          {examples?.length === 0 ? (
            <p>Gõ vài chữ trong tên hoặc địa chỉ, gợi ý sẽ hiện ngay bên dưới ô tìm.</p>
          ) : (
            <ul className="examples" aria-busy={examples === null}>
              {(examples ?? [null, null, null]).map((example, i) => (
                <li key={i}>
                  {example ? (
                    <button type="button" onClick={() => onSearch(example.text)}>
                      <span>{example.way}</span>
                      <strong>{example.text}</strong>
                      <span className="count">{formatNumber(example.count)} nơi</span>
                    </button>
                  ) : (
                    <span className="placeholder" />
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
      <section aria-labelledby="start-sources">
        <h2 id="start-sources">Kết quả lấy từ đâu</h2>
        <SourceCards dataset={dataset} vietmap={vietmap} />
      </section>
    </div>
  )
}
