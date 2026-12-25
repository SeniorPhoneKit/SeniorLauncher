package app.phueber.seniorlauncher;

/**
 * Which of several wordings, at which size, fits on one line. Pure, unit
 * tested; {@link FitText} measures and shows it.
 */
final class TextFit {
    interface Width {
        float of(int wording, int size);
    }

    final int wording;
    final int size;
    final boolean fits;

    private TextFit(int wording, int size, boolean fits) {
        this.wording = wording;
        this.size = size;
        this.fits = fits;
    }

    /**
     * The first (fullest) wording that fits at min or larger, as large as it
     * goes. None fits: the last one, fits = false, at min.
     */
    static TextFit pick(int wordings, int min, int max, float available, Width width) {
        for (int w = 0; w < wordings; w++) {
            for (int size = max; size >= min; size--) {
                if (width.of(w, size) <= available) return new TextFit(w, size, true);
            }
        }
        return new TextFit(wordings - 1, min, false);
    }
}
