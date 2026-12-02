package com.diamon.ptc.pro;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.TimeUnit;

/**
 * Pruebas de la lógica temporal del Pase Pro de 15 minutos.
 * No requieren Android: validan el redondeo que usa la interfaz para mostrar
 * solo minutos y el vencimiento exacto del pase.
 */
public class ProPassManagerTest {

    @Test
    public void passDurationIsFifteenMinutes() {
        assertEquals(TimeUnit.MINUTES.toMillis(15), ProPassManager.PASS_DURATION_MS);
    }

    @Test
    public void expiredPassReturnsZeroMinutes() {
        long now = 1_000_000L;
        assertEquals(0, ProPassManager.minutesRemaining(now, now));
        assertEquals(0, ProPassManager.minutesRemaining(now - 1, now));
    }

    @Test
    public void activePassRoundsUpSoItNeverShowsZero() {
        long now = 1_000_000L;
        assertEquals(1, ProPassManager.minutesRemaining(now + 1, now));
        assertEquals(1, ProPassManager.minutesRemaining(now + TimeUnit.MINUTES.toMillis(1), now));
        assertEquals(2, ProPassManager.minutesRemaining(
                now + TimeUnit.MINUTES.toMillis(1) + 1, now));
    }

    @Test
    public void fullPassShowsFifteenMinutes() {
        long now = 1_000_000L;
        assertEquals(15, ProPassManager.minutesRemaining(
                now + ProPassManager.PASS_DURATION_MS, now));
        assertTrue(ProPassManager.PASS_DURATION_MS
                == TimeUnit.MINUTES.toMillis(15));
    }
}
