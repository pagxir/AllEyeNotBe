package net.cachefiles.walleye.ui.dashboard;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Checkable;
import android.widget.FrameLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import net.cachefiles.walleye.R;

public class NotbeProfileView extends FrameLayout implements Checkable {
    private boolean mTag = false;
    private String mTagValue = "";
    private String mUntagValue = "";
    private TextView mTitleView = null;
    private RadioButton mSelected = null;

    public NotbeProfileView(Context context, AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.profile_notbe, this, true);

        mTitleView = (TextView) findViewById(R.id.title);
        mSelected = (RadioButton) findViewById(R.id.profile_selected);
    }

    @Override
    public boolean isChecked() {
        mTitleView.setText(mTag? mTagValue: mUntagValue);
        mSelected.setVisibility(mTag? View.VISIBLE: View.INVISIBLE);
        // mTag = mSelected.isChecked();
        return mSelected.isChecked();
    }

    @Override
    public void setChecked(boolean checked) {
        mTag = checked;
        mTitleView.setText(mTag? mTagValue: mUntagValue);
        mSelected.setVisibility(mTag? View.VISIBLE: View.INVISIBLE);
        mSelected.setChecked(checked);
    }

    @Override
    public void toggle() {
        mTag = !mTag;
        mTitleView.setText(mTag? mTagValue: mUntagValue);
        mSelected.setVisibility(mTag? View.VISIBLE: View.INVISIBLE);
        mSelected.toggle();
    }

    public void setText(String text) {
        mTagValue = text;
        mUntagValue = "$" + text;
        mSelected.setVisibility(mTag? View.VISIBLE: View.INVISIBLE);
        mTitleView.setText(mTag? mTagValue: mUntagValue);
    }
}
