package com.revivelink.host

import android.app.Activity
import android.os.Bundle

/**
 * Lançador do Helper — ABERTURA SILENCIOSA (pedido explícito do dono).
 * Tocar no ícone: inicia (ou confirma) o serviço em primeiro plano e fecha
 * na hora, sem desenhar NADA na tela — o aparelho alvo costuma estar longe,
 * com a tela quebrada, ou na mão de alguém que não precisa ver nada.
 *
 * O estado real do Helper fica visível no APP controlador (aba VPS → lista
 * de aparelhos com online/offline e última hora vista). A notificação do
 * serviço em primeiro plano continua existindo (exigência do Android para
 * serviços persistentes — transparência do sistema).
 */
class HeadlessTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            HostService.start(this)
        } catch (_: Throwable) {
            // sem permissão de notificação (Android 13+) o FGS ainda inicia;
            // qualquer falha real é registrada pelo HostService
        }
        // Abertura silenciosa: nada é inflado, nada aparece.
        finish()
    }
}
