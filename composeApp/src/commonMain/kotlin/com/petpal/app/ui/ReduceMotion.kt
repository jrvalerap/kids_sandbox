package com.petpal.app.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * true si el sistema pide reducir el movimiento (en Android: animaciones desactivadas en
 * Accesibilidad u Opciones de desarrollador). Con él, la mascota no se balancea en reposo ni
 * reacciona con saltos: su adorno de personalidad queda fijo (tabla de movimiento de Stitch).
 */
val LocalReduceMotion = staticCompositionLocalOf { false }
