/** A fictitious file with the columns that the search reads. */
const SAMPLE = `Id,Name,Address,Point
CH-001,Cửa hàng mẫu Lê Lợi,"1 Lê Lợi, Phường Sài Gòn, Thành phố Hồ Chí Minh","10.7731,106.7031"
CH-002,Cửa hàng mẫu Tràng Tiền,"2 Tràng Tiền, Phường Cửa Nam, Thành phố Hà Nội","21.0245,105.8551"
CH-003,Kho mẫu Hải Châu,"3 Bạch Đằng, Phường Hải Châu, Thành phố Đà Nẵng","16.0718,108.2246"
`

/** The mark at the start makes Excel read the accents as UTF-8. */
export const sampleFile = () => new Blob([`\uFEFF${SAMPLE.replaceAll('\n', '\r\n')}`], { type: 'text/csv;charset=utf-8' })

export function downloadSample() {
  const url = URL.createObjectURL(sampleFile())
  const link = document.createElement('a')
  link.href = url
  link.download = 'geosearch-mau.csv'
  link.click()
  URL.revokeObjectURL(url)
}
