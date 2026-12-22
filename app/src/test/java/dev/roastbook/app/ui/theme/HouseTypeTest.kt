package dev.roastbook.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

/** The family's type scale (as in the other Merriment Labs apps) where Roastbook's own roles carry it. */
class HouseTypeTest {
    private fun check(style: TextStyle, size: Int, line: Int, weight: FontWeight) {
        assertEquals("$size over $line, ${weight.weight}", Triple(size.toFloat(), line.toFloat(), weight), Triple(style.fontSize.value, style.lineHeight.value, style.fontWeight))
    }

    // The two titles are set in Roastbook's display face, at its own weights.
    @Test fun theHomeTitleIs28Over34() = check(RoastbookTypography.headlineMedium, 28, 34, FontWeight.ExtraBold)
    @Test fun aPagesTitleIs22Over28() = check(RoastbookTypography.titleLarge, 22, 28, FontWeight.Bold)

    @Test fun sectionLabelsAre14Over20SemiBold() {
        check(RoastbookTypography.titleSmall, 14, 20, FontWeight.SemiBold)
        check(RoastbookTypography.labelMedium, 14, 20, FontWeight.SemiBold)
    }

    @Test fun aRowTitleIs16Over22Medium() = check(RowTitleStyle, 16, 22, FontWeight.Medium)
    @Test fun bodyTextIs16Over24() = check(RoastbookTypography.bodyLarge, 16, 24, FontWeight.Normal)

    @Test fun supportingTextIs14Over20() {
        check(RoastbookTypography.bodyMedium, 14, 20, FontWeight.Normal)
        check(RoastbookTypography.bodySmall, 14, 20, FontWeight.Normal)
        check(NotesStyle, 14, 20, FontWeight.Normal)
    }

    @Test fun aButtonIs15Over20SemiBold() = check(RoastbookTypography.labelLarge, 15, 20, FontWeight.SemiBold)
    @Test fun finePrintIs12Over16() = check(RoastbookTypography.labelSmall, 12, 16, FontWeight.Normal)
}
