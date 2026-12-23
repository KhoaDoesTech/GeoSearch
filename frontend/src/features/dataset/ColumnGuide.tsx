import { Icon } from '../../shared/ui/Icon'
import { downloadSample } from './sample'

const REQUIRED = 'Bắt buộc'
const COLUMNS: { names: string; need: string; meaning: string; example: string }[] = [
  { names: 'Id', need: REQUIRED, meaning: 'Mã riêng của địa điểm', example: 'CH-001' },
  { names: 'Name', need: REQUIRED, meaning: 'Tên để tìm', example: 'Cửa hàng mẫu Lê Lợi' },
  { names: 'Address', need: 'Nên có', meaning: 'Địa chỉ để tìm và lọc theo tỉnh', example: '1 Lê Lợi, Phường Sài Gòn, …' },
  { names: 'Point', need: REQUIRED, meaning: 'Vĩ độ và kinh độ trong một ô, cách nhau dấu phẩy', example: '10.7731,106.7031' },
  { names: 'Lat và Lng', need: 'Thay cho Point', meaning: 'Vĩ độ và kinh độ ở hai cột', example: '10.7731 và 106.7031' },
  { names: 'Cột khác', need: 'Tuỳ bạn', meaning: 'Giữ nguyên và hiện trong chi tiết', example: 'Phone, Giờ mở cửa' },
]

/** What a file has to look like. */
export function ColumnGuide() {
  return (
    <section className="panel column-guide" aria-labelledby="columns-title">
      <header>
        <h2 id="columns-title">File cần có những cột nào</h2>
        <button type="button" className="button" onClick={downloadSample}>
          <Icon name="download" />
          Tải file mẫu
        </button>
      </header>
      <table>
        <thead>
          <tr>
            <th scope="col">Cột</th>
            <th scope="col">Cần có</th>
            <th scope="col">Ý nghĩa</th>
            <th scope="col">Ví dụ</th>
          </tr>
        </thead>
        <tbody>
          {COLUMNS.map(({ names, need, meaning, example }) => (
            <tr key={names}>
              <th scope="row">{names}</th>
              <td className={need === REQUIRED ? 'required' : undefined}>{need}</td>
              <td>{meaning}</td>
              <td className="example">{example}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="hint">
        Dòng đầu tiên là tên cột. Dùng tên tiếng Việt cũng được: Mã, Tên, Địa chỉ, Toạ độ, Vĩ độ, Kinh độ.
      </p>
    </section>
  )
}
