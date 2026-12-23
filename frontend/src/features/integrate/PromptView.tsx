import { absoluteUrl } from '../../shared/api/config'
import { CopyButton } from '../../shared/ui/CopyButton'
import { withServer } from './promptText'

/** The prompt for an AI coding assistant, already with the address of this server. */
export function PromptView() {
  const prompt = withServer(absoluteUrl('/'))
  return (
    <section className="panel prompt-view" aria-labelledby="prompt-title">
      <header>
        <div>
          <h2 id="prompt-title">Nhờ trợ lý AI viết phần tích hợp</h2>
          <p>
            Dán đoạn này vào trợ lý lập trình bạn dùng, trong dự án của bạn. Nó mô tả API, cách xử lý lỗi và những điều cần
            tránh. Hãy đọc lại mã trước khi đưa vào ứng dụng.
          </p>
        </div>
        <CopyButton text={prompt} label="Sao chép prompt" primary />
      </header>
      <pre className="wrapped" tabIndex={0} aria-label="Nội dung prompt" lang="en">
        {prompt}
      </pre>
    </section>
  )
}
