/** Whether a host name means the machine of the reader, which others cannot reach by it. */
export const isThisMachine = (host: string) => /^(localhost|.+\.localhost|127(\.\d+){3}|\[::1\])$/.test(host)
