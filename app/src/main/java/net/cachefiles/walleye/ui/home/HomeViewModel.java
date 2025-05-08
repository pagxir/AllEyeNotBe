package net.cachefiles.walleye.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class HomeViewModel extends ViewModel {
    private final MutableLiveData<String> mText;
    private final MutableLiveData<Boolean> mState;
    private final MutableLiveData<Boolean> mIpv6State;
    private final MutableLiveData<Boolean> mIpv4State;
    private final MutableLiveData<Boolean> mCustomState;

    public HomeViewModel() {
        mIpv6State = new MutableLiveData<>();
        mIpv6State.setValue(false);

        mIpv4State = new MutableLiveData<>();
        mIpv4State.setValue(false);

        mState = new MutableLiveData<>();
        mState.setValue(false);

        mCustomState = new MutableLiveData<>();
        mCustomState.setValue(false);

        mText = new MutableLiveData<>();
        mText.setValue("");
    }

    public LiveData<Boolean> getState() {
        return mState;
    }

    public LiveData<String> getText() {
        return mText;
    }

    public LiveData<Boolean> getIpv6State() {
        return mIpv6State;
    }

    public LiveData<Boolean> getCustomState() {
        return mCustomState;
    }

    public LiveData<Boolean> getIpv4State() {
        return mIpv4State;
    }

    public void setText(String text) {
        mText.setValue(text);
    }

    public void setState(boolean state) {
        mState.setValue(state);
    }

    public void setIpv6State(boolean state) {
        mIpv6State.setValue(state);
    }

    public void setIpv4State(boolean state) {
        mIpv4State.setValue(state);
    }

    public void setCustomState(boolean state) {
        mCustomState.setValue(state);
    }
}
