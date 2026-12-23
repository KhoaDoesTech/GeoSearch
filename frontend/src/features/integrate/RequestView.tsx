import { useMemo, useState, type ReactNode } from 'react'
import { absoluteUrl } from '../../shared/api/config'
import type { SearchOptions } from '../../shared/api/search'
import type { PlaceResponse, ServerInfo } from '../../shared/api/types'
import { isThisMachine } from '../../shared/lib/host'
import { VIETMAP_SIGN_UP } from '../../shared/lib/links'
import { Segmented, type Choice } from '../../shared/ui/Segmented'
import { curlOf, importCommandOf, javascriptOf, kotlinOf, swiftOf } from './code'
import { CodeBlock } from './CodeBlock'

type Language = keyof typeof WRITERS
const WRITERS = { curl: curlOf, javascript: javascriptOf, swift: swiftOf, kotlin: kotlinOf }
const LANGUAGES: Choice<Language>[] = [
  { value: 'curl', label: 'cURL' },
  { value: 'javascript', label: 'JavaScript' },
  { value: 'swift', label: 'Swift' },
  { value: 'kotlin', label: 'Kotlin' },
]

const IS_WINDOWS = navigator.userAgent.includes('Windows')

/** What an application needs of a result, shown until there is a real one. */
const RESULT_FIELDS = [
  ['display', 'Tên và địa chỉ, để hiện cho người dùng'],
  ['source', 'dataset là dữ liệu riêng, vietmap là VietMap'],
  ['id, ref_id', 'Mã trong dữ liệu của bạn, mã của VietMap'],
  ['point', 'Vĩ độ,kinh độ. VietMap không gửi kèm kết quả tìm'],
  ['payload', 'Mọi cột trong file của bạn, đúng như trong file'],
]

interface Props {
  text: string
  options: SearchOptions
  /** The answer to this search, null until there is one. */
  response: PlaceResponse | null
  info: Partial<ServerInfo>
}

/** The request behind the search of the page, its answer, and what else a developer needs to call the API. */
export function RequestView({ text, options, response, info }: Props) {
  const [language, setLanguage] = useState<Language>('curl')
  const code = WRITERS[language]({ text, options, absolute: absoluteUrl })
  const forPhones = language === 'swift' || language === 'kotlin'
  const answer = useMemo(() => (response ? JSON.stringify(response, null, 2) : ''), [response])
  return (
    <div className="request-view">
      <section className="panel" aria-label="Yêu cầu">
        <div className="code-with-hint request-code">
          <CodeBlock
            title="yêu cầu"
            head={<Segmented legend="Ngôn ngữ" choices={LANGUAGES} value={language} onChoose={setLanguage} />}
            code={code}
            wrap={language === 'curl'}
          />
          <p className="hint">
            {forPhones && isThisMachine(new URL(absoluteUrl('/')).hostname)
              ? 'Trên điện thoại, thay localhost bằng địa chỉ của máy chủ.'
              : 'Các bộ lọc đang chọn ở mục Tìm kiếm có trong yêu cầu này.'}
          </p>
        </div>
        <div className="code-with-hint">
          <CodeBlock title="Nạp file bằng dòng lệnh" code={importCommandOf(new URL(absoluteUrl('/')), IS_WINDOWS)} wrap />
          <p className="hint">
            Mở terminal ở thư mục GeoSearch, nơi có file <code>geosearch.cmd</code> và <code>geosearch.sh</code>, rồi chạy
            lệnh này. {IS_WINDOWS ? 'Linux, macOS' : 'Windows'}:{' '}
            <code>{IS_WINDOWS ? './geosearch.sh' : '.\\geosearch.cmd'} import places.xlsx</code>.
            {info.admin_key_required && ' Lệnh lấy khoá quản trị từ biến môi trường GEOSEARCH_ADMIN_KEY.'}
          </p>
        </div>
        <ServerFacts info={info} />
      </section>
      <section className="panel" aria-label="Kết quả trả về">
        {answer ? (
          <CodeBlock title="Kết quả trả về (JSON)" code={answer} />
        ) : (
          <>
            <h3>Mỗi kết quả có gì</h3>
            <dl className="server-facts">
              {RESULT_FIELDS.map(([field, meaning]) => (
                <Fact key={field} label={<code>{field}</code>}>
                  {meaning}
                </Fact>
              ))}
            </dl>
            <p className="hint">Bấm Gửi để xem kết quả thật của câu tìm.</p>
          </>
        )}
      </section>
    </div>
  )
}

function ServerFacts({ info }: { info: Partial<ServerInfo> }) {
  const { version, vietmap_enabled: vietmap, admin_key_required: keyRequired, api_docs_enabled: docs } = info
  const api = absoluteUrl('/api/v1')
  return (
    <dl className="server-facts">
      <Fact label="Địa chỉ API">{api}</Fact>
      <Fact label="Tài liệu API">
        {docs === false ? 'Đang tắt (GEOSEARCH_API_DOCS=false)' : <ExternalLink href={absoluteUrl('/scalar')} />}
      </Fact>
      {docs !== false && (
        <Fact label="OpenAPI">
          <ExternalLink href={absoluteUrl('/openapi')} />
        </Fact>
      )}
      {vietmap !== undefined && (
        <Fact label="VietMap">
          {vietmap ? 'Đã bật' : <ExternalLink href={VIETMAP_SIGN_UP}>Chưa có khoá, đăng ký tại VietMap</ExternalLink>}
        </Fact>
      )}
      {keyRequired !== undefined && (
        <Fact label="Khi thay đổi dữ liệu">{keyRequired ? 'Cần khoá ở header X-API-Key' : 'Không cần khoá'}</Fact>
      )}
      {version && <Fact label="Phiên bản máy chủ">{version}</Fact>}
    </dl>
  )
}

function Fact({ label, children }: { label: ReactNode; children: ReactNode }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  )
}

/** Shows its address unless it has another text. */
function ExternalLink({ href, children }: { href: string; children?: ReactNode }) {
  return (
    <a href={href} target="_blank" rel="noopener noreferrer">
      {children ?? href}
    </a>
  )
}
