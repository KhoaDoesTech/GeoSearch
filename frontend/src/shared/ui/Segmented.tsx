import { useId } from 'react'

export interface Choice<T extends string> {
  value: T
  label: string
}

interface Props<T extends string> {
  /** Only read by screen readers. */
  legend: string
  choices: Choice<T>[]
  value: T
  onChoose: (value: T) => void
}

/** One choice out of a few, made of radio buttons so that the keyboard works as expected. */
export function Segmented<T extends string>({ legend, choices, value, onChoose }: Props<T>) {
  const name = useId()
  return (
    <fieldset className="segmented">
      <legend className="visually-hidden">{legend}</legend>
      {choices.map((choice) => (
        <label key={choice.value}>
          <input type="radio" name={name} checked={value === choice.value} onChange={() => onChoose(choice.value)} />
          <span>{choice.label}</span>
        </label>
      ))}
    </fieldset>
  )
}
