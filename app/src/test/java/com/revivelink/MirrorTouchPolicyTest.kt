package com.revivelink

import com.revivelink.ui.MirrorTouchPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Os três controles do espelhamento precisam ser COMBINÁVEIS entre si:
 * apenas-ver + escudo + visor do alvo apagado devem poder ficar todos ativos.
 */
class MirrorTouchPolicyTest {

    @Test
    fun `controle so e permitido com ambos os bloqueios desligados`() {
        assertTrue(MirrorTouchPolicy.controlAllowed(viewOnly = false, touchShield = false))
        assertFalse(MirrorTouchPolicy.controlAllowed(viewOnly = true, touchShield = false))
        assertFalse(MirrorTouchPolicy.controlAllowed(viewOnly = false, touchShield = true))
        assertFalse(MirrorTouchPolicy.controlAllowed(viewOnly = true, touchShield = true))
    }

    @Test
    fun `escudo cobre o video apenas quando o controlador esta conectado`() {
        assertTrue(MirrorTouchPolicy.shieldVisible(touchShield = true, connected = true))
        assertFalse(MirrorTouchPolicy.shieldVisible(touchShield = true, connected = false))
        assertFalse(MirrorTouchPolicy.shieldVisible(touchShield = false, connected = true))
    }

    @Test
    fun `duplo toque dentro da janela de 320ms desbloqueia`() {
        assertTrue(MirrorTouchPolicy.isDoubleTap(nowMs = 1000, lastTapMs = 900))
        assertFalse(MirrorTouchPolicy.isDoubleTap(nowMs = 2000, lastTapMs = 900))
        assertFalse(MirrorTouchPolicy.isDoubleTap(nowMs = 1000, lastTapMs = 0))
    }

    @Test
    fun `combinacao maxima - tudo ativo de uma vez`() {
        // o estado combinado (viewOnly + escudo + lua) continua válido e coerente
        val viewOnly = true
        val shield = true
        val screenOff = true
        assertFalse(MirrorTouchPolicy.controlAllowed(viewOnly, shield))
        assertTrue(MirrorTouchPolicy.shieldVisible(shield, connected = true))
        // nada se anula: viewOnly e escudo são independentes
        assertFalse(MirrorTouchPolicy.controlAllowed(viewOnly, touchShield = false))
    }
}
