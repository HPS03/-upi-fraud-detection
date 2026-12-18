let ctx: AudioContext | null = null

/** A short two-tone chime for CRITICAL alerts, synthesised with Web Audio (no audio file). */
export function playAlertChime() {
  try {
    ctx ??= new AudioContext()
    const now = ctx.currentTime
    ;[880, 660].forEach((freq, i) => {
      const osc = ctx!.createOscillator()
      const gain = ctx!.createGain()
      osc.type = 'sine'
      osc.frequency.value = freq
      gain.gain.setValueAtTime(0.0001, now + i * 0.16)
      gain.gain.exponentialRampToValueAtTime(0.18, now + i * 0.16 + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, now + i * 0.16 + 0.15)
      osc.connect(gain).connect(ctx!.destination)
      osc.start(now + i * 0.16)
      osc.stop(now + i * 0.16 + 0.16)
    })
  } catch {
    /* audio blocked until the user interacts with the page: ignore */
  }
}
