import { useCallback, useEffect, useRef, useState } from 'react'

const TIMEOUT_MS = 10_000

/** The user's position from the browser, as "lat,lng". */
export function useGeolocation(onFound: (point: string) => void) {
  const [locating, setLocating] = useState(false)
  const [error, setError] = useState('')
  /** The request whose answer is waited for, null when none is. */
  const waiting = useRef<symbol | null>(null)

  /** An answer that comes later is not used, because the user has given a position or left. */
  const cancel = useCallback(() => {
    waiting.current = null
    setLocating(false)
  }, [])
  useEffect(() => cancel, [cancel])

  function locate() {
    // Browsers only give the position to pages on localhost or HTTPS.
    if (!('geolocation' in navigator) || !window.isSecureContext) {
      setError('Trình duyệt chỉ cho lấy vị trí khi trang dùng HTTPS. Bạn vẫn nhập toạ độ được ở bên dưới.')
      return
    }
    const request = Symbol()
    waiting.current = request
    setLocating(true)
    setError('')
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        if (waiting.current !== request) return
        setLocating(false)
        onFound(`${coords.latitude.toFixed(6)},${coords.longitude.toFixed(6)}`)
      },
      ({ code, PERMISSION_DENIED }) => {
        if (waiting.current !== request) return
        setLocating(false)
        setError(
          code === PERMISSION_DENIED
            ? 'Trình duyệt đang chặn quyền vị trí của trang này.'
            : 'Chưa lấy được vị trí. Hãy thử lại hoặc nhập toạ độ.',
        )
      },
      { timeout: TIMEOUT_MS },
    )
  }

  return { locate, locating, error, cancel }
}
