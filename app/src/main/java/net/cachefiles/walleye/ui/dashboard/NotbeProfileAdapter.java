package net.cachefiles.walleye.ui.dashboard;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.RadioButton;
import android.widget.TextView;

import net.cachefiles.walleye.R;

public class NotbeProfileAdapter extends BaseAdapter {

    private Context mContext = null;
    private String[] mProfiles = null;
    private static LayoutInflater mInflater = null;

    public NotbeProfileAdapter(Context context, String[] data) {
        mContext = context;
        mProfiles = data;
        mInflater = (LayoutInflater) context
                .getSystemService(Context.LAYOUT_INFLATER_SERVICE);
    }

    @Override
    public int getCount() {
        return mProfiles.length;
    }

    @Override
    public Object getItem(int position) {
        return mProfiles[position];
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;

        if (view == null) {
           view = new NotbeProfileView(mContext, null);
        }

        NotbeProfileView profileView = (NotbeProfileView)view;

        profileView.setText(mProfiles[position].replaceFirst("\\|.*", ""));

        return view;
    }
}
