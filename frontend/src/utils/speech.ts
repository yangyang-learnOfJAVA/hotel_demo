import { ref, onBeforeUnmount } from 'vue'

interface Recognition {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult(event: { results: ArrayLike<ArrayLike<{ transcript: string }>> }): void
  onerror(event: { error: string }): void
  onend(): void
  start(): void
  stop(): void
}

export function useSpeech(append: (value: string) => void, warn: (value: string) => void) {
  const recording = ref(false)
  let active: Recognition | undefined
  let retry: number | undefined
  let timeout: number | undefined
  function stopSpeech() {
    recording.value = false
    window.clearTimeout(retry)
    window.clearTimeout(timeout)
    active?.stop()
  }
  function startSpeech() {
    const api = window as Window & { SpeechRecognition?: new () => Recognition; webkitSpeechRecognition?: new () => Recognition }
    const Engine = api.SpeechRecognition ?? api.webkitSpeechRecognition
    if (!Engine) return warn('浏览器不支持语音识别，请使用键盘听写或手动输入')
    const engine = new Engine()
    active = engine
    recording.value = true
    engine.lang = 'zh-CN'
    engine.continuous = true
    engine.interimResults = true
    let empty = 0
    let received = false
    function listen() {
      received = false
      try { engine.start() } catch {
        stopSpeech()
        warn('语音启动失败，请检查麦克风权限')
      }
    }
    engine.onresult = event => {
      if (active !== engine) return
      const transcript = Array.from(event.results, row => row[0].transcript).join('').trim()
      if (transcript) {
        received = true
        empty = 0
        append(transcript)
      }
    }
    engine.onerror = ({ error }) => {
      if (active !== engine || !recording.value || error === 'no-speech') return
      stopSpeech()
      warn(error === 'network' ? '浏览器语音服务连接失败，请检查网络或使用键盘听写' : '请检查麦克风和语音识别权限（' + error + '）')
    }
    engine.onend = () => {
      if (active !== engine || !recording.value) return
      if (!received && ++empty >= 5) {
        stopSpeech()
        return warn('没有听到声音，请检查麦克风后重试')
      }
      if (received) append('')
      retry = window.setTimeout(listen, 400)
    }
    timeout = window.setTimeout(stopSpeech, 60000)
    listen()
  }
  function dispose() {
    stopSpeech()
    active = undefined
  }
  onBeforeUnmount(dispose)
  return { recording, startSpeech, stopSpeech, dispose }
}
