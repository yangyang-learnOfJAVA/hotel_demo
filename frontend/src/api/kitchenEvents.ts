import { readToken } from '@/utils/session'

// Native EventSource cannot attach the Bearer header. Never put credentials in the URL.
export function subscribeKitchen(refresh: () => void, setLive: (value: boolean) => void) {
  const controller = new AbortController()
  const { signal } = controller
  let retry: ReturnType<typeof setTimeout>
  let live = false
  async function connect() {
    try {
      const response = await fetch('/api/purchase/requisitions/events', {
        headers: { Authorization: 'Bearer ' + readToken(), Accept: 'text/event-stream' },
        signal,
      })
      if (!response.ok || !response.body || !response.headers.get('content-type')?.includes('text/event-stream')) return
      const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
      let buffer = ''
      while (!signal.aborted) {
        const { done, value } = await reader.read()
        if (done) break
        const lines = (buffer + value).split(/\r?\n/)
        buffer = lines.pop() ?? ''
        if (lines.some(line => line.startsWith('data:'))) {
          live = true
          setLive(true)
          refresh()
        }
      }
    } catch {
      // Poll while reconnecting, including when a reverse proxy does not support SSE.
    } finally {
      live = false
      setLive(false)
      if (!signal.aborted) retry = setTimeout(connect, 5000)
    }
  }
  void connect()
  const fallback = setInterval(() => { if (!live) refresh() }, 2000)
  const reconcile = setInterval(() => { if (live) refresh() }, 60000)
  return () => {
    controller.abort()
    clearTimeout(retry)
    clearInterval(fallback)
    clearInterval(reconcile)
  }
}
