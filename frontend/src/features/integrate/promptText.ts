/** A copy of docs/prompts/integrate-geosearch.md, because the image is built from frontend/ alone. A test compares both. */
import prompt from './prompt.md?raw'

/** The prompt with the address of a server in the blank for it. */
export const withServer = (address: string) => prompt.replace(/`<BASE_URL[^>`]*>`/, () => `\`${address.replace(/\/$/, '')}\``)
