import { useEffect, useState, type FormEvent } from 'react'
import { MAX_QUERY_LENGTH } from '../../shared/api/search'
import type { ServerInfo } from '../../shared/api/types'
import { Message } from '../../shared/ui/Message'
import { OpenServerNote } from '../dataset/OpenServerNote'
import type { Search } from '../search/useSearch'
import { PromptView } from './PromptView'
import { RequestView } from './RequestView'
import { ScoringView } from './ScoringView'
import type { TriedWeights } from './weights'
import './integrate.css'

/** The parts of the page, by the end of their address. The first one is shown without it. */
const VIEWS = [
  { view: '', label: 'Gọi API' },
  { view: 'cham-diem', label: 'Chấm điểm' },
  { view: 'prompt', label: 'Prompt cho AI' },
]

/** Finds something in most data and at VietMap. */
const FIRST_TEXT = 'tran phu'

interface Props {
  search: Search
  info: Partial<ServerInfo>
  view: string
}

/** For developers: the request behind a search, how results are ranked, and a prompt to integrate the API. */
export function IntegratePage({ search, info, view }: Props) {
  const { text, options, shown, error, repeat } = search
  const [tried, setTried] = useState<TriedWeights>({})
  const current = VIEWS.some((known) => known.view === view) ? view : ''
  const response = shown?.response.query === text ? shown.response : null
  return (
    <div className="wrap page">
      <header className="page-head">
        <div>
          <h1 tabIndex={-1}>Tích hợp</h1>
          <p>Gọi API tìm kiếm từ ứng dụng của bạn. Trang này cũng dùng chính API đó.</p>
        </div>
      </header>
      <OpenServerNote info={info} />
      <nav className="views" aria-label="Các phần của Tích hợp">
        {VIEWS.map(({ view: target, label }) => (
          <a
            key={target}
            href={target ? `#tich-hop/${target}` : '#tich-hop'}
            aria-current={target === current ? 'page' : undefined}
          >
            {label}
          </a>
        ))}
      </nav>
      {current !== 'prompt' && <TextForm search={search} />}
      {current === '' && error && (
        <Message tone="error" problem={error}>
          <button type="button" className="button" onClick={repeat}>
            Thử lại
          </button>
        </Message>
      )}
      {current === '' && <RequestView text={text || FIRST_TEXT} options={options} response={response} info={info} />}
      {current === 'cham-diem' && <ScoringView text={text} options={options} tried={tried} onTry={setTried} />}
      {current === 'prompt' && <PromptView />}
    </div>
  )
}

/** The same search as on the start page, so that both always show the same one. */
function TextForm({ search: { text, loading, submit } }: { search: Search }) {
  const [typed, setTyped] = useState(text || FIRST_TEXT)
  useEffect(() => {
    if (text) setTyped(text)
  }, [text])
  return (
    <form
      className="text-form joined"
      onSubmit={(event: FormEvent) => {
        event.preventDefault()
        submit(typed)
      }}
    >
      <label htmlFor="integrate-text">Câu tìm</label>
      <input
        id="integrate-text"
        className="input"
        maxLength={MAX_QUERY_LENGTH}
        autoComplete="off"
        value={typed}
        onChange={(event) => setTyped(event.target.value)}
      />
      <button type="submit" className="button primary" aria-busy={loading}>
        {loading && <span className="spinner" />}
        Gửi
      </button>
    </form>
  )
}
