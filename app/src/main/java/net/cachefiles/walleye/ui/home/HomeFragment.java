package net.cachefiles.walleye.ui.home;

import android.net.VpnService;
import android.content.Intent;
import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.widget.Button;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.EditText;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import net.cachefiles.walleye.DownloadTask;
import net.cachefiles.walleye.databinding.FragmentHomeBinding;

public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        HomeViewModel homeViewModel =
                new ViewModelProvider(getActivity()).get(HomeViewModel.class);

        binding = FragmentHomeBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        final Switch switchView = binding.switch1;
        final CheckBox checkBox1 = binding.checkBox;
        final CheckBox checkBoxV4 = binding.checkBoxV4;
        final CheckBox checkBoxCustom = binding.checkBoxCustom;

        final EditText editText1 = binding.editTextText;
        final Button updateButton1 = binding.updateButton;

        homeViewModel.getState().observe(getViewLifecycleOwner(), state -> {
            switchView.setText(state? "On": "Off");
            switchView.setChecked(state);
        });

        homeViewModel.getText().observe(getViewLifecycleOwner(), editText1::setText);
	homeViewModel.getIpv6State().observe(getViewLifecycleOwner(), checkBox1::setChecked);
	homeViewModel.getIpv4State().observe(getViewLifecycleOwner(), checkBoxV4::setChecked);

        checkBox1.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Log.d("HomeFragment", "isChecked " + isChecked);
                homeViewModel.setIpv6State(isChecked);
            }
        });

        checkBoxV4.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Log.d("HomeFragment", "isCheckedv4 " + isChecked);
                homeViewModel.setIpv4State(isChecked);
            }
        });

        checkBoxCustom.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Log.d("HomeFragment", "isCheckedCustom " + isChecked);
                homeViewModel.setCustomState(isChecked);
            }
        });

        final ActivityResultCallback<ActivityResult> callback = new ActivityResultCallback<ActivityResult>() {
            @Override
            public void onActivityResult(ActivityResult result) {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    // Intent data = result.getData();
                    homeViewModel.setState(true);
                } else {
                    homeViewModel.setState(false);
                }
            }
        };

        ActivityResultLauncher<Intent> mActivityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), callback);

        switchView.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton compoundButton, boolean b) {
                Log.d("HomeFragment", "state " + b);
                Intent permissionIntent = VpnService.prepare(getActivity());

                if (permissionIntent != null) {
                    mActivityResultLauncher.launch(permissionIntent);
                    return;
                }

                homeViewModel.setState(b);
            }
        });

        updateButton1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new DownloadTask(getContext()).execute("https://resolver.603030.xyz/notatall/NotBeConf.txt");
            }
        });

        return root;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
