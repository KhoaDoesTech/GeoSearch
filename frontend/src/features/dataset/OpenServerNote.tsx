import type { ServerInfo } from '../../shared/api/types'
import { isThisMachine } from '../../shared/lib/host'
import { Message } from '../../shared/ui/Message'

/** Whether others can reach the page and change the data without a key. An older server does not tell, then nobody warns. */
export const isOpenToOthers = (info: Partial<ServerInfo>, host: string) =>
  info.admin_key_required === false && !isThisMachine(host)

/** A warning for the one who set up the server. */
export function OpenServerNote({ info }: { info: Partial<ServerInfo> }) {
  if (!isOpenToOthers(info, location.hostname)) return null
  return (
    <Message
      tone="warning"
      problem={{
        message: 'Ai mở được trang này cũng sửa và xoá được dữ liệu. Nhờ người quản trị đặt khoá cho máy chủ.',
        detail: 'Đặt biến môi trường GEOSEARCH_ADMIN_KEY trên máy chủ, rồi khởi động lại.',
      }}
    />
  )
}
