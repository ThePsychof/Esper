package com.thepsychof.esper.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class EsperSnackbarTest {
    @Test
    fun notificationTypesHaveDistinctIconsAndSemanticAccents() {
        assertEquals(
            EsperNotificationPresentation(EsperGlyph.CHECK, EsperNotificationAccent.PRIMARY),
            notificationPresentation(EsperNotificationType.SUCCESS),
        )
        assertEquals(
            EsperNotificationPresentation(EsperGlyph.ERROR, EsperNotificationAccent.ERROR),
            notificationPresentation(EsperNotificationType.ERROR),
        )
        assertEquals(
            EsperNotificationPresentation(EsperGlyph.WARNING, EsperNotificationAccent.WARNING),
            notificationPresentation(EsperNotificationType.WARNING),
        )
        assertEquals(
            EsperNotificationPresentation(EsperGlyph.INFO, EsperNotificationAccent.SECONDARY),
            notificationPresentation(EsperNotificationType.INFORMATION),
        )
    }
}
