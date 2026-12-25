package app.phueber.seniorlauncher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TextFitTest {
    private static TextFit pick(float available, String... wordings) {
        return TextFit.pick(wordings.length, 16, 22, available, (w, size) -> wordings[w].length() * size * 0.5f);
    }

    @Test public void theFullDateAtFullSizeWhenThereIsRoom() {
        TextFit f = pick(300, "Freitag, 25. Dezember", "Freitag, 25. Dez.");
        assertEquals(0, f.wording);
        assertEquals(22, f.size);
    }

    @Test public void shrinksBeforeItShortens() {
        TextFit f = pick(170, "Freitag, 25. Dezember", "Freitag, 25. Dez.");
        assertEquals(0, f.wording);
        assertEquals(16, f.size);
    }

    @Test public void shortensRatherThanCutsAndGrowsAgain() {
        TextFit f = pick(160, "Freitag, 25. Dezember", "Freitag, 25. Dez.");
        assertEquals(1, f.wording);
        assertEquals(18, f.size);
        assertTrue(f.fits);
    }

    @Test public void nothingFits() {
        TextFit f = pick(20, "Freitag, 25. Dezember", "Fr., 25. Dez.");
        assertEquals(1, f.wording);
        assertFalse(f.fits);
    }
}
