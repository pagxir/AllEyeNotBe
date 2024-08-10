package net.cachefiles.walleye.ui.dashboard;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.ListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import net.cachefiles.walleye.R;
import net.cachefiles.walleye.databinding.FragmentDashboardBinding;

import android.util.Log;
import java.util.ArrayList;

public class DashboardFragment extends Fragment {

    private FragmentDashboardBinding binding;
    private int index = -1;

    final static String LOG_TAG = "WalleyeUI";

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        DashboardViewModel dashboardViewModel =
                new ViewModelProvider(getActivity()).get(DashboardViewModel.class);

        binding = FragmentDashboardBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        final ListView listView = binding.list1;
        // dashboardViewModel.getText().observe(getViewLifecycleOwner(), textView::setText);

        final String[] profiles = {
            "racknerd|udp://foo.603030.xyz:8080",
            "churros|udp://ipv4-jp.603030.xyz:8080",
            "raksmart|udp://one.cachefiles.net:8080", 
            "churros-v6|udp://ipv6-jp.603030.xyz:8080",
            "bluenose-v6|udp://inner.cachefiles.net:8080"
        };

        final ArrayList<String> profileArray = new ArrayList<String>();
        profileArray.add("racknerd");
        profileArray.add("churros");
        profileArray.add("raksmart");
        profileArray.add("churros6");
        profileArray.add("bluenose");

        ArrayAdapter adapter = new ArrayAdapter(getContext(), R.layout.profile_notbe, profileArray); 

        listView.setAdapter(adapter);
        listView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);

        if (index != -1) {
            listView.setItemChecked(index, true);
        }

        listView.setOnItemClickListener(new ListView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> arg0, View arg1, int arg2, long arg3) {
                if (arg2 != -1) {
                    String url = profiles[arg2].replaceFirst(".*\\|", "");
                    Log.d(LOG_TAG, "onItemClick: arg2=" + arg2 + " url=" + url);
                    dashboardViewModel.setURL(url);
                    index = arg2;
                }
            }
        });

        return root;
    }


    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            index = savedInstanceState.getInt("INDEX");
        }
    }

    @Override
    public void onSaveInstanceState(Bundle saveState) {
        super.onSaveInstanceState(saveState);
        saveState.putInt("INDEX", index);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
