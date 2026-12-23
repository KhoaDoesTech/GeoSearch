import { useRef, type Ref } from 'react'

interface Props {
  label: string
  disabled?: boolean
  onFile: (file: File) => void
  ref?: Ref<HTMLButtonElement>
}

/** Opens the file dialog of the browser. */
export function FileButton({ label, disabled, onFile, ref }: Props) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <>
      <button ref={ref} type="button" className="button primary" disabled={disabled} onClick={() => input.current?.click()}>
        {label}
      </button>
      <input
        ref={input}
        type="file"
        accept=".xlsx,.csv,.json"
        hidden
        aria-label="File dữ liệu"
        onChange={(event) => {
          const chosen = event.target.files?.[0]
          // Otherwise choosing the same file again would not be noticed.
          event.target.value = ''
          if (chosen) onFile(chosen)
        }}
      />
    </>
  )
}
