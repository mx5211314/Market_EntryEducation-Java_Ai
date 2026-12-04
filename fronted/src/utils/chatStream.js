// 按 SSE 事件边界解析，跨网络分片保留未完成的行和事件。
export const createChatStreamParser = (onEvent) => {
  let buffer = ''
  let event = 'message'
  let lines = []
  const dispatch = () => {
    if (lines.length) onEvent({ event, data: lines.join('\n') })
    event = 'message'
    lines = []
  }
  const consume = (line) => {
    if (!line) return dispatch()
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) lines.push(line.slice(5).replace(/^ /, ''))
  }
  return {
    push(chunk) {
      buffer += chunk
      let index
      while ((index = buffer.indexOf('\n')) >= 0) {
        consume(buffer.slice(0, index).replace(/\r$/, ''))
        buffer = buffer.slice(index + 1)
      }
    },
    finish() {
      if (buffer) consume(buffer.replace(/\r$/, ''))
      buffer = ''
      dispatch()
    }
  }
}
