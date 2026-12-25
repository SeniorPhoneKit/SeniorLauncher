package app.phueber.seniorlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.Layout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.widget.TextView;

/**
 * A text that shrinks a little, then takes a shorter wording, to stay on one
 * line (the date), or shrinks a little before a long word is broken in two (a
 * tile's label: the second line would come off the icon). Chosen while
 * measuring, where the width is known, so nothing flickers.
 */
@SuppressLint("ViewConstructor") // built in code only
final class FitText extends TextView {
    private final int min;
    private final int max;
    private final int otherwise;
    private CharSequence[] wordings = { "" };

    /**
     * max in sp; min in dp, so that a large font size setting has more room to
     * give before a word breaks, and is still never smaller than min without
     * it (Integer.MAX_VALUE: never shrink, only
     * take a shorter wording). otherwise (sp): the size when no wording fits on one line.
     */
    FitText(Context c, int min, int max, int otherwise) {
        super(c);
        this.max = px(TypedValue.COMPLEX_UNIT_SP, max);
        this.min = min == Integer.MAX_VALUE ? this.max
                : Math.min(this.max, px(TypedValue.COMPLEX_UNIT_DIP, min));
        this.otherwise = px(TypedValue.COMPLEX_UNIT_SP, otherwise);
        setTextColor(Ui.color(c, R.color.text_black));
        setTextSize(TypedValue.COMPLEX_UNIT_PX, this.max);
    }

    /** The fullest first. */
    void setWordings(CharSequence... fullestFirst) {
        wordings = fullestFirst;
        setText(fullestFirst[0]);
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && width > 0) {
            TextPaint p = new TextPaint(getPaint());
            TextFit f = TextFit.pick(wordings.length, min, max, width, (w, size) -> {
                p.setTextSize(size);
                return (float) Math.ceil(Layout.getDesiredWidth(wordings[w], p));
            });
            int size = f.fits ? f.size : otherwise;
            if (getTextSize() != size) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            if (!getText().toString().contentEquals(wordings[f.wording])) setText(wordings[f.wording]);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private int px(int unit, int value) {
        return Math.round(TypedValue.applyDimension(unit, value, getResources().getDisplayMetrics()));
    }
}
