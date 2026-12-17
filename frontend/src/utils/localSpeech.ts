import { computed, onBeforeUnmount, ref } from 'vue'
import request from '@/utils/request'
import type { ApiResult } from '@/types/api'

async function pcm16(blob: Blob) {
  const decoder = new OfflineAudioContext(1, 1, 16000)
  const audio = await decoder.decodeAudioData(await blob.arrayBuffer())
  const samples = audio.getChannelData(0).subarray(0, 480000)
  if (samples.length < 1600) throw new Error('录音过短')
  const pcm = new DataView(new ArrayBuffer(samples.length * 2))
  for (let i = 0; i < samples.length; i++) {
    pcm.setInt16(i * 2, Math.max(-32768, Math.min(32767, samples[i] * 32768)), true)
  }
  return pcm.buffer
}

export function useLocalSpeech(append: (text: string) => void, warn: (text: string) => void) {
  const phase = ref<'idle' | 'asking' | 'listening' | 'processing'>('idle')
  const seconds = ref(0)
  const busy = computed(() => phase.value !== 'idle')
  const label = computed(() => ({
    idle: '本地语音输入', asking: '等待麦克风授权', listening: '停止录音 · ' + seconds.value + ' 秒', processing: '本地识别中'
  })[phase.value])
  let generation = 0
  let recorder: MediaRecorder | undefined
  let timer: number | undefined
  function release() {
    window.clearInterval(timer)
    recorder?.stream.getTracks().forEach(track => track.stop())
    recorder = undefined
  }
  function disposeLocal() {
    generation++
    release()
    phase.value = 'idle'
  }
  async function toggleLocal() {
    if (phase.value === 'listening') {
      phase.value = 'processing'
      recorder?.stop()
      return
    }
    if (busy.value) return
    if (!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder) {
      return warn('当前浏览器无法录音，请使用 HTTPS 或本机 localhost 打开')
    }
    warn('')
    const id = ++generation
    phase.value = 'asking'
    let stream: MediaStream | undefined
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, noiseSuppression: true, echoCancellation: true } })
      if (generation !== id) {
        stream.getTracks().forEach(t => t.stop())
        return
      }
      const mic = recorder = new MediaRecorder(stream)
      const chunks: Blob[] = []
      mic.ondataavailable = event => { if (event.data.size) chunks.push(event.data) }
      mic.onerror = () => {
        if (id !== generation) return
        disposeLocal()
        warn('录音中断，请检查麦克风')
      }
      mic.onstop = async () => {
        if (id !== generation) return
        release()
        phase.value = 'processing'
        try {
          const pcm = await pcm16(new Blob(chunks, { type: mic.mimeType }))
          if (id !== generation) return
          const { data } = await request.post<ApiResult<string>>('/purchase/requisitions/speech', pcm,
            { headers: { 'Content-Type': 'application/octet-stream' } })
          if (id !== generation) return
          if (data.data?.trim()) append(data.data.trim())
          else warn('未听清，请靠近麦克风重新录制')
        } catch {
          if (id === generation) warn('未完成本地识别，请重新录音或选择浏览器听写')
        } finally {
          if (id === generation) phase.value = 'idle'
        }
      }
      mic.start()
      seconds.value = 0
      phase.value = 'listening'
      timer = window.setInterval(() => {
        if (++seconds.value >= 30) void toggleLocal()
      }, 1000)
    } catch {
      stream?.getTracks().forEach(t => t.stop())
      if (id === generation) {
        disposeLocal()
        warn('无法开启录音，请检查麦克风权限')
      }
    }
  }
  onBeforeUnmount(disposeLocal)
  return { phase, busy, label, toggleLocal, disposeLocal }
}
