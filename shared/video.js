(() => {
  const videos = [...document.querySelectorAll('video')].filter(video => video.clientWidth && video.videoWidth)
  const video = videos.find(item => document.fullscreenElement?.contains(item)) || videos.find(item => !item.paused) || videos[0]
  if (!video) return 0
  if (!video.quietfinSeek) {
    video.quietfinSeek = delta => {
      if (!Number.isFinite(video.duration) || !video.seekable.length) return false
      if (delta) video.currentTime = Math.max(0, Math.min(video.duration, video.currentTime + delta))
      return true
    }
    document.addEventListener('dblclick', event => {
      const full = document.fullscreenElement
      if (!full?.contains(video) || event.target.closest('button,input,a,[role=button]')) return
      const rect = video.getBoundingClientRect()
      const fraction = (event.clientX - rect.left) / rect.width
      if (fraction < 0 || fraction > 1 || event.clientY > rect.bottom - 52) return
      const delta = fraction < .3 ? -15 : fraction > .7 ? 15 : 0
      if (delta && video.quietfinSeek(delta)) {
        event.preventDefault()
        event.stopImmediatePropagation()
      }
    }, true)
  }
  window.quietfinSeek = video.quietfinSeek
  return video.videoWidth / video.videoHeight
})()
