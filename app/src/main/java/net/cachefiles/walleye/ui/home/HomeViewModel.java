package net.cachefiles.walleye.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class HomeViewModel extends ViewModel {

    private final MutableLiveData<String> mText;
    private boolean mState = false;

    public HomeViewModel() {
        mText = new MutableLiveData<>();
        mText.setValue("This is home fragment");
    }

    public LiveData<String> getText() {
        return mText;
    }

    public void setState(boolean state) {
        mState = state;
        mText.setValue(state? "On": "Off");
    }

    public boolean isState() {
        return mState;
    }
}