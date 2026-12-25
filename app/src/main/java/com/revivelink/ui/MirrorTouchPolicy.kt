package com.revivelink.ui

/**
 * Política pura dos toggles de interação do espelhamento — os três controles
 * são independentes e combináveis entre si:
 *  - viewOnly («Apenas ver»): o controlador não envia toques ao alvo;
 *  - touchShield (escudo): além de não enviar, o vídeo fica coberto no
 *    controlador (anti-toque acidental na TELA DO CONTROLADOR);
 *  - isPhysicalScreenOff (lua): apaga o visor do ALVO (nada visível lá).
 */
object MirrorTouchPolicy {

    /** O controlador pode enviar toques ao alvo? */
    fun controlAllowed(viewOnly: Boolean, touchShield: Boolean): Boolean =
        !viewOnly && !touchShield

    /** O vídeo no controlador deve ficar coberto pelo escudo? */
    fun shieldVisible(touchShield: Boolean, connected: Boolean): Boolean =
        touchShield && connected

    /** Duplo-toque dentro da janela desbloqueia/alterna (ms). */
    fun isDoubleTap(nowMs: Long, lastTapMs: Long, windowMs: Long = 320L): Boolean =
        lastTapMs > 0 && nowMs - lastTapMs < windowMs
}
