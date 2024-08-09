package net.cachefiles.walleye.ui.dashboard;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class DashboardViewModel extends ViewModel {

    private final MutableLiveData<String> mText;

    public DashboardViewModel() {
        mText = new MutableLiveData<>();
        mText.setValue("udp://one.cachefiles.net:8080");
    }

    public LiveData<String> getText() {
        return mText;
    }

    public void setURL(String url) {
        mText.setValue(url);
    }
}
