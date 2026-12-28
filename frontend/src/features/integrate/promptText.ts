import prompt from './prompt.md?raw'

/** The prompt with the address of a server in the blank for it. */
export const withServer = (address: string) => prompt.replace(/`<BASE_URL[^>`]*>`/, () => `\`${address.replace(/\/$/, '')}\``)
