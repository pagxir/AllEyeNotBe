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

import android.content.Context;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public class DashboardFragment extends Fragment {

    private FragmentDashboardBinding binding;
    private int index = -1;

    final static String LOG_TAG = "WalleyeUI";

    private String[] loadProfile(Context context) {
        String line;
        List<String> lines = new ArrayList<>();

        try {
            FileInputStream fis = context.openFileInput("NotBeConf.txt");
            // FileInputStream fis = context.getExternalFilesDir(null).getAbsolutePath() + "/" + "NotBeConfig.txt";
            BufferedReader reader = new BufferedReader(new InputStreamReader(fis));
            while ((line = reader.readLine()) != null) lines.add(line);
            reader.close();

        } catch (Exception e) {
            e.printStackTrace();
        }

        return lines.toArray(new String[0]);
    }

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        DashboardViewModel dashboardViewModel =
                new ViewModelProvider(getActivity()).get(DashboardViewModel.class);

        binding = FragmentDashboardBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        final ListView listView = binding.list1;
        // dashboardViewModel.getText().observe(getViewLifecycleOwner(), textView::setText);

        final String[] profiles = loadProfile(getContext());
        final ArrayList<String> profileArray = new ArrayList<String>();
        final ArrayList<String> profileContent = new ArrayList<String>();

        for (String item: profiles) {
            String[] parts = item.split("\\|");
            if (parts.length > 1 && !parts[0].startsWith("#")) {
                profileContent.add(parts[1]);
                profileArray.add(parts[0]);
            }
        }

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
                    // String url = profiles[arg2].replaceFirst(".*\\|", "");
                    String url = profileContent.get(arg2);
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
