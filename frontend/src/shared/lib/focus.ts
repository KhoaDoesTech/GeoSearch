/** Keeps the focus on the page when the control that has it goes away with what it did. */
export const focusMain = () => document.querySelector('main')?.focus({ preventScroll: true })
