package com.adarsh.fgdatabridge;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.*;
import android.provider.Settings;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.*;

import java.util.*;
import java.io.*;
import android.util.Base64;
import java.text.SimpleDateFormat;

public class MainActivity extends Activity {

    private final int BG = Color.rgb(9, 15, 32);
    private final int CARD = Color.rgb(20, 29, 53);
    private final int CARD_ELEVATED = Color.rgb(28, 40, 72);
    private final int BLUE = Color.rgb(63, 140, 255);
    private final int CYAN = Color.rgb(45, 212, 191);
    private final int PURPLE = Color.rgb(168, 85, 247);
    private final int EMERALD = Color.rgb(16, 185, 129);
    private final int GOLD = Color.rgb(250, 204, 21);
    private final int ROSE = Color.rgb(244, 63, 94);
    private final int WHITE = Color.WHITE;
    private final int BLACK = Color.BLACK;
    private final int MUTED = Color.rgb(160, 174, 200);

    private static final String MSG_CHANNEL_ID = "sb_messages_channel";
    private static final String UPDATE_CHANNEL_ID = "sb_updates_channel";
    private static final int APP_VERSION_CODE = 1;

    // --- AdMob Rewarded Ad Section ---
    private RewardedAd rewardedAd;
    private boolean isLoadingRewardedAd = false;
    private static final String TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917";
    private static final String LIVE_REWARDED_AD_UNIT_ID = "ca-app-pub-2890252040711831/4822596466";
    private static final String ACTIVE_REWARDED_AD_UNIT_ID = TEST_REWARDED_AD_UNIT_ID;

    private FrameLayout contentFrame;
    private LinearLayout bottomNavigation;
    private String currentTab = "Home";

    private FirebaseAuth auth;
    private FirebaseFirestore db;

    private String profileName = "User";
    private String memberId = "";
    private String profilePhoto = "";

    private ListenerRegistration chatListener;
    private ListenerRegistration messageListener;
    private ListenerRegistration friendProfileListener;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView downloadView;
    private TextView uploadView;
    private SpeedMeterView homeSpeedMeter;
    private SpeedMeterView dataSpeedMeter;

    private long lastRx = 0, lastTx = 0;
    private double latestDownKB = 0, latestUpKB = 0;
    private double goalKBps = 1024.0;
    private int tttScoreX = 0, tttScoreO = 0, tttDraws = 0;
    private static final int PICK_PROFILE_PHOTO = 501;
    private static final int REQ_POST_NOTIFICATIONS = 502;
    private boolean notifPromptedInChat = false;
    private boolean initialMsgSnapshotLoaded = false;
    private final Set<String> notifiedMessageIds = new HashSet<>();

    private final Runnable speedRunnable = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            updateSpeed();
            handler.postDelayed(this, 2000);
        }
    };

            @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        contentFrame = findViewById(R.id.contentFrame);
        bottomNavigation = findViewById(R.id.bottomNavigation);

        try {
            auth = FirebaseAuth.getInstance();
            db = FirebaseFirestore.getInstance();
        } catch (Throwable t) {
            toast("Firebase init error: " + t.getMessage());
        }

        try {
            MobileAds.initialize(this, initializationStatus -> {});
            loadRewardedAd();
        } catch (Throwable t) {
            toast("AdMob init error: " + t.getMessage());
        }

        try {
            ensureNotificationChannels();
            lastRx = Math.max(0, TrafficStats.getTotalRxBytes());
            lastTx = Math.max(0, TrafficStats.getTotalTxBytes());
            handler.post(speedRunnable);
        } catch (Throwable t) {
            toast("Startup error: " + t.getMessage());
        }

        if (auth == null || auth.getCurrentUser() == null) {
            showLogin();
        } else {
            loadMyProfile();
        }
    }

    @Override
    protected void onDestroy() {
        rewardedAd = null;
        clearListeners();
        handler.removeCallbacks(speedRunnable);
        super.onDestroy();
    }

    private void loadRewardedAd() {
        if (isLoadingRewardedAd || rewardedAd != null) return;
        isLoadingRewardedAd = true;

        AdRequest adRequest = new AdRequest.Builder().build();
        RewardedAd.load(this, ACTIVE_REWARDED_AD_UNIT_ID, adRequest, new RewardedAdLoadCallback() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError adError) {
                isLoadingRewardedAd = false;
                rewardedAd = null;
            }

            @Override
            public void onAdLoaded(@NonNull RewardedAd ad) {
                isLoadingRewardedAd = false;
                rewardedAd = ad;
                attachRewardedAdCallbacks(ad);
            }
        });
    }
    

    @Override
    protected void onDestroy() {
        rewardedAd = null;
        clearListeners();
        handler.removeCallbacks(speedRunnable);
        super.onDestroy();
    }

    private void loadRewardedAd() {
        if (isLoadingRewardedAd || rewardedAd != null) return;
        isLoadingRewardedAd = true;

        AdRequest adRequest = new AdRequest.Builder().build();
        RewardedAd.load(this, ACTIVE_REWARDED_AD_UNIT_ID, adRequest, new RewardedAdLoadCallback() {
            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError adError) {
                isLoadingRewardedAd = false;
                rewardedAd = null;
            }

            @Override
            public void onAdLoaded(@NonNull RewardedAd ad) {
                isLoadingRewardedAd = false;
                rewardedAd = ad;
                attachRewardedAdCallbacks(ad);
            }
        });
    }

    private void attachRewardedAdCallbacks(RewardedAd ad) {
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                rewardedAd = null;
                loadRewardedAd();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                rewardedAd = null;
                loadRewardedAd();
            }
        });
    }

    private void showRewardedAd(Runnable onRewardEarned) {
        if (rewardedAd == null) {
            toast("Ad अभी लोड हो रहा है, थोड़ी देर में try करें");
            loadRewardedAd();
            return;
        }

        rewardedAd.show(this, rewardItem -> {
            toast("Reward मिला: " + rewardItem.getAmount() + " " + rewardItem.getType());
            if (onRewardEarned != null) onRewardEarned.run();
        });
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureChatNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || hasNotificationPermission() || notifPromptedInChat) return;
        notifPromptedInChat = true;
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            boolean granted = grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            toast(granted ? "Chat notifications enabled" : "Chat notifications disabled");
        }
    }

    private void ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel msgCh = new NotificationChannel(MSG_CHANNEL_ID, "Chat Messages", NotificationManager.IMPORTANCE_HIGH);
        msgCh.setDescription("Notifications for incoming chat messages");
        nm.createNotificationChannel(msgCh);
        NotificationChannel updCh = new NotificationChannel(UPDATE_CHANNEL_ID, "App Updates", NotificationManager.IMPORTANCE_DEFAULT);
        updCh.setDescription("Notifications when a new app update is available");
        nm.createNotificationChannel(updCh);
    }

    private void showIncomingMessageNotification(String chatId, String senderName, String msgText) {
        if (isFinishing() || isDestroyed() || !hasNotificationPermission()) return;
        ensureNotificationChannels();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder nb = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, MSG_CHANNEL_ID)
                : new Notification.Builder(this);
        nb.setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setContentTitle(senderName == null || senderName.isEmpty() ? "New Message" : senderName)
                .setContentText(msgText == null ? "" : msgText)
                .setAutoCancel(true);
        nm.notify(Math.abs((chatId + senderName).hashCode()), nb.build());
    }

    private void openExternalUrlSafely(String url) {
        if (url == null) { toast("Update link set nahi hai"); return; }
        String clean = url.trim();
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) {
            toast("Invalid update URL");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(clean)));
        } catch (ActivityNotFoundException e) {
            toast("Browser available nahi hai");
        }
    }

    private void checkForAppUpdate(LinearLayout targetContainer) {
        db.collection("app_config").document("android").get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed() || !doc.exists()) return;
            Long latestCode = doc.getLong("latestVersionCode");
            String notes = doc.getString("updateNotes");
            String url = doc.getString("updateUrl");
            if (latestCode == null || latestCode <= APP_VERSION_CODE) return;

            if (targetContainer != null && targetContainer.getChildCount() == 0) {
                LinearLayout banner = new LinearLayout(this);
                banner.setOrientation(LinearLayout.VERTICAL);
                banner.setPadding(16, 14, 16, 14);
                banner.setBackground(accentCard(GOLD));
                banner.addView(text("Update Available (v" + latestCode + ")", 16, GOLD));
                banner.addView(text(notes == null || notes.isEmpty() ? "Naya update aa gaya hai, app update karein." : notes, 13, WHITE));
                Button updBtn = buttonColored("UPDATE NOW", GOLD);
                updBtn.setOnClickListener(v -> openExternalUrlSafely(url));
                banner.addView(updBtn);
                targetContainer.addView(banner);
            }

            if (hasNotificationPermission()) {
                ensureNotificationChannels();
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    Notification.Builder nb = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                            ? new Notification.Builder(this, UPDATE_CHANNEL_ID)
                            : new Notification.Builder(this);
                    nb.setSmallIcon(android.R.drawable.sym_def_app_icon)
                            .setContentTitle("SOCIAL BRIDGE Update")
                            .setContentText("Naya version available hai. Update karein.")
                            .setAutoCancel(true);
                    nm.notify(9901, nb.build());
                }
            }
        });
    }

    private int tabAccent(String name) {
        if ("Data".equals(name)) return CYAN;
        if ("Games".equals(name)) return PURPLE;
        if ("Chats".equals(name)) return EMERALD;
        if ("Profile".equals(name)) return GOLD;
        return BLUE;
    }

    private GradientDrawable rounded(int c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(c); d.setCornerRadius(24);
        d.setStroke(1, Color.argb(95, 140, 180, 255));
        return d;
    }

    private GradientDrawable accentCard(int accent) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{CARD_ELEVATED, CARD});
        d.setCornerRadius(26);
        d.setStroke(2, Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)));
        return d;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL); l.setPadding(16, 16, 16, 20); l.setBackgroundColor(BG);
        return l;
    }

    private LinearLayout card() { LinearLayout l = column(); l.setBackground(rounded(CARD)); return l; }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setPadding(0, 6, 0, 6);
        return t;
    }

    private TextView heading(String s) { TextView t = text(s, 24, WHITE); t.setTypeface(null, Typeface.BOLD); return t; }
    private Button button(String s) { return buttonColored(s, tabAccent(currentTab)); }

    private Button buttonColored(String s, int color) {
        Button b = new Button(this); b.setText(s);
        b.setTextColor(color == GOLD ? Color.rgb(15, 23, 42) : WHITE);
        b.setTypeface(null, Typeface.BOLD); b.setAllCaps(false); b.setBackground(rounded(color));
        return b;
    }

    private EditText edit(String hint) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setTextColor(WHITE);
        e.setHintTextColor(MUTED); e.setHint(hint); e.setPadding(16, 12, 16, 12); e.setBackground(rounded(CARD));
        return e;
    }

    private LinearLayout passwordBox(EditText password) {
        LinearLayout box = new LinearLayout(this); box.setGravity(Gravity.CENTER_VERTICAL); box.setBackground(rounded(CARD));
        password.setBackgroundColor(Color.TRANSPARENT); box.addView(password, new LinearLayout.LayoutParams(0, -2, 1));
        TextView eye = text("👁", 20, WHITE); eye.setPadding(12, 12, 12, 12); box.addView(eye);
        eye.setOnClickListener(v -> {
            boolean h = (password.getInputType() & 0x80) == 0x80;
            password.setInputType(h ? (1 | 0x80) : 129); eye.setText(h ? "🙈" : "👁"); password.setSelection(password.length());
        });
        return box;
    }

    private ScrollView scrollPage(LinearLayout p) { ScrollView s = new ScrollView(this); s.setFillViewport(true); s.addView(p); return s; }
    private void openPage(View v) { contentFrame.removeAllViews(); contentFrame.addView(v, new FrameLayout.LayoutParams(-1, -1)); }
    private void toast(String s) { if (!isFinishing() && !isDestroyed()) Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void clearListeners() {
        if (messageListener != null) { messageListener.remove(); messageListener = null; }
        if (chatListener != null) { chatListener.remove(); chatListener = null; }
        if (friendProfileListener != null) { friendProfileListener.remove(); friendProfileListener = null; }
    }

    private void showLogin() {
        clearListeners(); bottomNavigation.setVisibility(View.GONE);
        LinearLayout page = column(); page.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(heading("SOCIAL BRIDGE")); page.addView(text("Welcome back! Login to continue.", 14, MUTED));
        EditText email = edit("Email address"), password = edit("Password"); password.setInputType(129);
        page.addView(email); page.addView(passwordBox(password));
        Button login = buttonColored("LOGIN", BLUE), reg = buttonColored("CREATE NEW ACCOUNT", PURPLE);
        page.addView(login); page.addView(reg);
        login.setOnClickListener(v -> {
            String em = email.getText().toString().trim(), pw = password.getText().toString();
            if (em.isEmpty() || pw.isEmpty()) { toast("Enter email and password"); return; }
            login.setEnabled(false);
            auth.signInWithEmailAndPassword(em, pw)
                    .addOnSuccessListener(r -> loadMyProfile())
                    .addOnFailureListener(e -> { login.setEnabled(true); toast("Login failed: " + e.getMessage()); });
        });
        reg.setOnClickListener(v -> showRegister());
        openPage(scrollPage(page));
    }

    private void showRegister() {
        clearListeners(); bottomNavigation.setVisibility(View.GONE);
        LinearLayout page = column(); page.addView(heading("CREATE ACCOUNT"));
        EditText name = edit("Your name"), email = edit("Email address"), password = edit("Password (minimum 6 characters)");
        password.setInputType(129);
        page.addView(name); page.addView(email); page.addView(passwordBox(password));
        Button create = buttonColored("SIGN UP", EMERALD), back = buttonColored("BACK TO LOGIN", BLUE);
        page.addView(create); page.addView(back);
        create.setOnClickListener(v -> {
            String n = name.getText().toString().trim(), em = email.getText().toString().trim(), pw = password.getText().toString();
            if (n.isEmpty() || em.isEmpty() || pw.length() < 6) { toast("Enter name, email and password of 6+ chars"); return; }
            create.setEnabled(false);
            auth.createUserWithEmailAndPassword(em, pw).addOnSuccessListener(r -> {
                FirebaseUser u = auth.getCurrentUser(); if (u == null) { create.setEnabled(true); return; }
                profileName = n;
                memberId = "SB" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
                Map<String, Object> d = new HashMap<>();
                d.put("uid", u.getUid()); d.put("name", n); d.put("memberId", memberId);
                d.put("email", em); d.put("photoBase64", ""); d.put("createdAt", FieldValue.serverTimestamp());
                db.collection("users").document(u.getUid()).set(d)
                        .addOnSuccessListener(x -> { toast("Account created!"); showHome(); })
                        .addOnFailureListener(e -> { create.setEnabled(true); toast("Save failed: " + e.getMessage()); });
            }).addOnFailureListener(e -> { create.setEnabled(true); toast("Signup failed: " + e.getMessage()); });
        });
        back.setOnClickListener(v -> showLogin());
        openPage(scrollPage(page));
    }

    private void loadMyProfile() {
        FirebaseUser u = auth.getCurrentUser(); if (u == null) { showLogin(); return; }
        db.collection("users").document(u.getUid()).get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed()) return;
            if (doc.exists()) {
                String n = doc.getString("name"), id = doc.getString("memberId"), p = doc.getString("photoBase64");
                if (n != null) profileName = n; if (id != null) memberId = id; if (p != null) profilePhoto = p;
            } else {
                profileName = "User";
                memberId = "SB" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
                Map<String, Object> d = new HashMap<>();
                d.put("uid", u.getUid()); d.put("name", profileName); d.put("memberId", memberId); d.put("email", u.getEmail()); d.put("photoBase64", "");
                db.collection("users").document(u.getUid()).set(d);
            }
            showHome();
        }).addOnFailureListener(e -> toast("Profile failed: " + e.getMessage()));
    }
        private ImageView makeAvatar(String b64, int size) {
        ImageView img = new ImageView(this);
        img.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        img.setScaleType(ImageView.ScaleType.CENTER_CROP); img.setBackground(rounded(CARD)); img.setClipToOutline(true);
        if (b64 != null && !b64.isEmpty()) {
            try {
                byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bm != null) { img.setImageBitmap(bm); return img; }
            } catch (Exception ignored) {}
        }
        img.setImageResource(android.R.drawable.sym_def_app_icon); return img;
    }

    private void chooseProfilePhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(i, "Choose profile photo"), PICK_PROFILE_PHOTO);
        } catch (ActivityNotFoundException e) {
            toast("Gallery app nahi mila");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_PROFILE_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            InputStream s = getContentResolver().openInputStream(data.getData());
            Bitmap orig = BitmapFactory.decodeStream(s); if (s != null) s.close();
            if (orig == null) { toast("Could not read image"); return; }
            Bitmap small = Bitmap.createScaledBitmap(orig, 256, 256, true);
            ByteArrayOutputStream out = new ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.JPEG, 55, out);
            byte[] bytes = out.toByteArray(); if (bytes.length > 400000) { toast("Choose smaller photo"); return; }
            String enc = Base64.encodeToString(bytes, Base64.NO_WRAP);
            FirebaseUser u = auth.getCurrentUser(); if (u == null) return;
            db.collection("users").document(u.getUid()).update("photoBase64", enc)
                    .addOnSuccessListener(v -> { profilePhoto = enc; toast("Photo updated"); showProfile(); })
                    .addOnFailureListener(e -> toast("Photo error: " + e.getMessage()));
        } catch (Exception e) { toast("Photo error: " + e.getMessage()); }
    }

    private void setupNavigation() {
        bottomNavigation.removeAllViews();
        addNav("⌂", "Home", BLUE, this::showHome);
        addNav("⚡", "Data", CYAN, this::showData);
        addNav("🕹", "Games", PURPLE, this::showGames);
        addNav("💬", "Chats", EMERALD, this::showChats);
        addNav("✦", "Profile", GOLD, this::showProfile);
    }

    private void addNav(String icon, String name, int accent, Runnable action) {
        boolean active = name.equals(currentTab);
        LinearLayout item = new LinearLayout(this); item.setGravity(Gravity.CENTER); item.setOrientation(LinearLayout.VERTICAL); item.setPadding(6, 4, 6, 4);
        GradientDrawable pill = new GradientDrawable(); pill.setCornerRadius(24);
        pill.setColor(active ? Color.argb(75, Color.red(accent), Color.green(accent), Color.blue(accent)) : Color.TRANSPARENT);
        pill.setStroke(active ? 2 : 0, active ? accent : Color.TRANSPARENT);
        item.setBackground(pill);
        TextView iv = text(icon, active ? 20 : 18, active ? WHITE : accent);
        TextView lv = text(name, 10, active ? accent : MUTED); if (active) lv.setTypeface(null, Typeface.BOLD);
        item.addView(iv); item.addView(lv); item.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1); lp.setMargins(3, 0, 3, 0);
        bottomNavigation.addView(item, lp);
    }

    private void showHome() {
        currentTab = "Home"; clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        LinearLayout page = column(), top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(heading("SOCIAL BRIDGE"), new LinearLayout.LayoutParams(0, -2, 1));
        Button search = buttonColored("⌕ Search", BLUE); search.setOnClickListener(v -> showFriendSearch()); top.addView(search); page.addView(top);

        LinearLayout updateSlot = new LinearLayout(this);
        updateSlot.setOrientation(LinearLayout.VERTICAL);
        page.addView(updateSlot);
        checkForAppUpdate(updateSlot);

        LinearLayout welcome = card(); welcome.setBackground(accentCard(BLUE));
        welcome.addView(text("Welcome back 👋", 14, MUTED)); welcome.addView(text(profileName, 23, WHITE)); page.addView(welcome);

        LinearLayout net = card(); net.setBackground(accentCard(CYAN));
        net.addView(text("NETWORK STATUS", 14, CYAN)); net.addView(text(getNetworkName(), 21, WHITE)); page.addView(net);

        LinearLayout sp = card(); sp.setBackground(accentCard(BLUE)); sp.setGravity(Gravity.CENTER_HORIZONTAL);
        sp.addView(text("GOAL SPEED METER", 15, CYAN));
        homeSpeedMeter = new SpeedMeterView(this);
        homeSpeedMeter.setGoalKBps(goalKBps);
        int gs = (int) (getResources().getDisplayMetrics().density * 215);
        sp.addView(homeSpeedMeter, new LinearLayout.LayoutParams(gs, gs));
        downloadView = text("Download: 0.00 KB/s", 15, WHITE); uploadView = text("Upload: 0.00 KB/s", 15, MUTED);
        sp.addView(downloadView); sp.addView(uploadView); page.addView(sp);

        LinearLayout fr = card(); fr.setBackground(accentCard(EMERALD));
        fr.addView(text("CONNECT WITH FRIENDS", 18, WHITE)); fr.addView(text("Find friends using Member ID.", 13, MUTED));
        Button find = buttonColored("FIND FRIENDS", EMERALD); find.setOnClickListener(v -> showFriendSearch()); fr.addView(find);
        Button rewardBtn = buttonColored("WATCH REWARD AD", GOLD);
        rewardBtn.setOnClickListener(v -> showRewardedAd(() -> toast("Bonus unlocked!")));
        fr.addView(rewardBtn);
        page.addView(fr);
        openPage(scrollPage(page)); syncSpeedViews();
    }

    private void showFriendSearch() {
        clearListeners(); if (auth.getCurrentUser() == null) { showLogin(); return; }
        LinearLayout page = column(); page.addView(heading("FIND FRIENDS"));
        EditText input = edit("Enter Member ID"); page.addView(input);
        LinearLayout res = card(); res.setBackground(accentCard(EMERALD)); page.addView(res);
        Button search = buttonColored("SEARCH", EMERALD); page.addView(search);
        search.setOnClickListener(v -> {
            String id = input.getText().toString().trim().toUpperCase(Locale.ROOT);
            if (id.isEmpty()) { input.setError("Enter Member ID"); return; }
            res.removeAllViews(); res.addView(text("Searching...", 14, WHITE));
            db.collection("users").whereEqualTo("memberId", id).limit(1).get().addOnSuccessListener(snap -> {
                if (isFinishing() || isDestroyed()) return;
                res.removeAllViews();
                if (snap.isEmpty()) { res.addView(text("User not found", 14, MUTED)); return; }
                DocumentSnapshot doc = snap.getDocuments().get(0);
                String uid = doc.getId(), name = doc.getString("name"), photo = doc.getString("photoBase64");
                FirebaseUser me = auth.getCurrentUser();
                if (me != null && uid.equals(me.getUid())) { res.addView(text("This is your own account", 14, MUTED)); return; }
                if (name == null) name = "Friend"; if (photo == null) photo = "";
                res.addView(makeAvatar(photo, 90)); res.addView(text(name, 20, WHITE)); res.addView(text("Member ID: " + id, 13, MUTED));
                Button chat = buttonColored("START CHAT", EMERALD); String fn = name;
                chat.setOnClickListener(x -> openChatWith(uid, fn)); res.addView(chat);
            }).addOnFailureListener(e -> toast("Search failed: " + e.getMessage()));
        });
        Button back = buttonColored("BACK HOME", BLUE); back.setOnClickListener(v -> showHome()); page.addView(back);
        openPage(scrollPage(page));
    }

    private void openChatWith(String friendUid, String friendName) {
        FirebaseUser me = auth.getCurrentUser(); if (me == null) return;
        ArrayList<String> ids = new ArrayList<>(); ids.add(me.getUid()); ids.add(friendUid); Collections.sort(ids);
        String chatId = ids.get(0) + "_" + ids.get(1);
        Map<String, Object> d = new HashMap<>(); d.put("participants", ids); d.put("updatedAt", FieldValue.serverTimestamp());
        db.collection("chats").document(chatId).set(d, SetOptions.merge())
                .addOnSuccessListener(v -> openChat(chatId, friendUid, friendName))
                .addOnFailureListener(e -> toast("Chat error: " + e.getMessage()));
    }

    private void confirmDeleteMessage(String chatId, DocumentSnapshot doc) {
        FirebaseUser me = auth.getCurrentUser();
        String senderId = doc.getString("senderId");
        if (me == null) return;
        boolean isMine = senderId != null && senderId.equals(me.getUid());
        ArrayList<String> options = new ArrayList<>();
        options.add("Delete for me");
        if (isMine) options.add("Delete for everyone");

        new AlertDialog.Builder(this)
                .setTitle("Delete Message")
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    String chosen = options.get(which);
                    DocumentReference ref = db.collection("chats").document(chatId)
                            .collection("messages").document(doc.getId());
                    Map<String, Object> patch = new HashMap<>();
                    if ("Delete for everyone".equals(chosen)) {
                        patch.put("deletedForEveryone", true);
                        patch.put("text", "This message was deleted");
                        ref.set(patch, SetOptions.merge())
                                .addOnSuccessListener(v -> toast("Deleted for everyone"))
                                .addOnFailureListener(e -> toast("Delete failed: " + e.getMessage()));
                    } else {
                        patch.put("deletedFor", FieldValue.arrayUnion(me.getUid()));
                        ref.set(patch, SetOptions.merge())
                                .addOnSuccessListener(v -> toast("Deleted for you"))
                                .addOnFailureListener(e -> toast("Delete failed: " + e.getMessage()));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteChat(String chatId, String friendName) {
        FirebaseUser me = auth.getCurrentUser();
        if (me == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete Chat")
                .setMessage(friendName + " ke saath chat hatana hai?")
                .setPositiveButton("Delete", (d, w) -> {
                    Map<String, Object> patch = new HashMap<>();
                    patch.put("deletedFor", FieldValue.arrayUnion(me.getUid()));
                    db.collection("chats").document(chatId)
                            .set(patch, SetOptions.merge())
                            .addOnSuccessListener(v -> toast("Chat removed"))
                            .addOnFailureListener(e -> toast("Failed: " + e.getMessage()));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showChats() {
        currentTab = "Chats"; clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        FirebaseUser me = auth.getCurrentUser(); if (me == null) { showLogin(); return; }
        LinearLayout page = column(); page.setBackgroundColor(BLACK);
        LinearLayout topBar = new LinearLayout(this); topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView hTitle = heading("MESSAGES"); hTitle.setTextColor(WHITE);
        topBar.addView(hTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView findBtn = text("+ Find", 16, WHITE); findBtn.setPadding(16, 8, 12, 8);
        findBtn.setOnClickListener(v -> showFriendSearch()); topBar.addView(findBtn); page.addView(topBar);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); page.addView(list);

        chatListener = db.collection("chats").whereArrayContains("participants", me.getUid()).addSnapshotListener((snap, err) -> {
            if (isFinishing() || isDestroyed()) return;
            if (err != null) { toast("Chat error: " + err.getMessage()); return; }
            if (snap == null) return; list.removeAllViews();
            if (snap.isEmpty()) {
                LinearLayout e = new LinearLayout(this); e.setOrientation(LinearLayout.VERTICAL); e.setPadding(18, 18, 18, 18);
                e.setBackgroundColor(BLACK); e.addView(text("No chats yet", 18, WHITE)); list.addView(e); return;
            }
            for (DocumentSnapshot doc : snap.getDocuments()) {
                List<String> delFor = (List<String>) doc.get("deletedFor");
                if (delFor != null && delFor.contains(me.getUid())) continue;
                List<String> ps = (List<String>) doc.get("participants"); if (ps == null) continue;
                String other = ""; for (String id : ps) if (!id.equals(me.getUid())) other = id;
                if (other.isEmpty()) continue;
                final String friendUid = other, chatId = doc.getId();
                db.collection("users").document(friendUid).get().addOnSuccessListener(uDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    String name = uDoc.getString("name"), photo = uDoc.getString("photoBase64");
                    if (name == null) name = "Friend"; if (photo == null) photo = "";
                    LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.HORIZONTAL); item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setPadding(14, 12, 14, 12);
                    GradientDrawable rowBg = new GradientDrawable(); rowBg.setColor(Color.rgb(18, 18, 18)); rowBg.setCornerRadius(20); rowBg.setStroke(1, WHITE);
                    item.setBackground(rowBg); item.addView(makeAvatar(photo, 58));
                    LinearLayout meta = new LinearLayout(this); meta.setOrientation(LinearLayout.VERTICAL); meta.setPadding(14, 0, 8, 0);
                    TextView nv = text(name, 17, WHITE); nv.setTypeface(null, Typeface.BOLD); meta.addView(nv);
                    meta.addView(text("Tap to open • Long-press to delete", 12, Color.rgb(180, 180, 180))); item.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, 12);
                    list.addView(item, lp); String fn = name;
                    item.setOnClickListener(v -> openChat(chatId, friendUid, fn));
                    item.setOnLongClickListener(v -> { confirmDeleteChat(chatId, fn); return true; });
                });
            }
        });
        openPage(scrollPage(page));
    }

    private void openChat(String chatId, String friendUid, String friendName) {
        clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        ensureChatNotificationPermission();
        initialMsgSnapshotLoaded = false;
        notifiedMessageIds.clear();

        LinearLayout page = column(); page.setPadding(12, 12, 12, 12); page.setBackgroundColor(BLACK);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(6, 8, 10, 8);
        top.setBackgroundColor(Color.TRANSPARENT);

        TextView back = new TextView(this);
        back.setText("←"); back.setTextSize(26); back.setTextColor(WHITE);
        back.setPadding(12, 6, 18, 6); back.setBackgroundColor(Color.TRANSPARENT);
        back.setOnClickListener(v -> showChats());
        top.addView(back);

        ImageView avatar = makeAvatar("", 46); LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(46, 46); avLp.setMargins(4, 0, 10, 0); top.addView(avatar, avLp);
        LinearLayout tb = new LinearLayout(this); tb.setOrientation(LinearLayout.VERTICAL);
        TextView title = heading(friendName); title.setTextSize(18); title.setTextColor(WHITE); tb.addView(title);
        TextView permHint = text(hasNotificationPermission() ? "Notifications ON • Long-press to delete" : "Notifications OFF • Tap to allow", 11, Color.rgb(190, 190, 190));
        permHint.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
                notifPromptedInChat = false;
                ensureChatNotificationPermission();
            } else {
                try {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Exception ignored) {}
            }
        });
        tb.addView(permHint);
        top.addView(tb, new LinearLayout.LayoutParams(0, -2, 1)); page.addView(top);

        friendProfileListener = db.collection("users").document(friendUid).addSnapshotListener((doc, err) -> {
            if (isFinishing() || isDestroyed() || err != null || doc == null || !doc.exists()) return;
            String n = doc.getString("name"), p = doc.getString("photoBase64");
            if (n != null) title.setText(n); if (p != null && !p.isEmpty()) avatar.setImageDrawable(makeAvatar(p, 46).getDrawable());
        });

        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(BLACK);
        LinearLayout msgs = new LinearLayout(this); msgs.setOrientation(LinearLayout.VERTICAL); msgs.setPadding(6, 12, 6, 12); msgs.setBackgroundColor(BLACK);
        scroll.addView(msgs); page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout emojiBar = new LinearLayout(this); emojiBar.setGravity(Gravity.CENTER); emojiBar.setPadding(4, 4, 4, 6); emojiBar.setBackgroundColor(BLACK);
        LinearLayout comp = new LinearLayout(this); comp.setGravity(Gravity.CENTER_VERTICAL); comp.setPadding(12, 6, 8, 6);
        GradientDrawable cBg = new GradientDrawable(); cBg.setColor(Color.rgb(22, 22, 22)); cBg.setCornerRadius(32); cBg.setStroke(1, WHITE); comp.setBackground(cBg);
        EditText input = edit("Message " + friendName + "..."); input.setBackgroundColor(Color.TRANSPARENT); input.setTextColor(WHITE); input.setHintTextColor(Color.rgb(150, 150, 150));
        comp.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        for (String em : new String[]{"👍", "❤️", "😂", "🔥", "⚡"}) {
            TextView chip = text(em, 17, WHITE); chip.setPadding(8, 4, 8, 4); chip.setOnClickListener(v -> input.append(em)); emojiBar.addView(chip);
        }
        page.addView(emojiBar);

        Button send = new Button(this);
        send.setText("➤"); send.setTextColor(BLACK); send.setTextSize(18); send.setTypeface(null, Typeface.BOLD); send.setAllCaps(false);
        send.setPadding(0, 0, 0, 0); send.setElevation(8f);
        GradientDrawable sendCircle = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{WHITE, Color.rgb(218, 224, 235)});
        sendCircle.setShape(GradientDrawable.OVAL);
        sendCircle.setStroke(2, CYAN);
        send.setBackground(sendCircle);
        int sendSz = (int) (getResources().getDisplayMetrics().density * 50);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(sendSz, sendSz);
        sendLp.setMargins(10, 0, 2, 0);
        comp.addView(send, sendLp);
        page.addView(comp);

        send.setOnClickListener(v -> {
            String m = input.getText().toString().trim(); if (m.isEmpty()) return;
            FirebaseUser u = auth.getCurrentUser(); if (u == null) return;
            Map<String, Object> d = new HashMap<>(); d.put("senderId", u.getUid()); d.put("text", m); d.put("createdAt", FieldValue.serverTimestamp());
            send.setEnabled(false);
            db.collection("chats").document(chatId).collection("messages").add(d).addOnSuccessListener(ref -> {
                input.setText(""); send.setEnabled(true);
                db.collection("chats").document(chatId).set(Collections.singletonMap("updatedAt", FieldValue.serverTimestamp()), SetOptions.merge());
            }).addOnFailureListener(e -> { send.setEnabled(true); toast("Send failed: " + e.getMessage()); });
        });

        SimpleDateFormat dayFmt = new SimpleDateFormat("dd MMM yyyy", Locale.getDefault());
        SimpleDateFormat timeFmt = new SimpleDateFormat("hh:mm a", Locale.getDefault());
        messageListener = db.collection("chats").document(chatId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING).addSnapshotListener((snap, err) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (err != null) { toast("Msg error: " + err.getMessage()); return; }
                    if (snap == null) return;
                    FirebaseUser me = auth.getCurrentUser(); String myUid = me != null ? me.getUid() : "";
                    msgs.removeAllViews(); String lastDay = "";
                    for (DocumentSnapshot doc : snap.getDocuments()) {
                        List<String> deletedFor = (List<String>) doc.get("deletedFor");
                        if (deletedFor != null && deletedFor.contains(myUid)) continue;

                        Boolean deletedForEveryone = doc.getBoolean("deletedForEveryone");
                        boolean isDeletedAll = Boolean.TRUE.equals(deletedForEveryone);
                        String sid = doc.getString("senderId");
                        String mt = isDeletedAll ? "This message was deleted" : doc.getString("text");
                        if (mt == null) mt = "";
                        Date cr = doc.getDate("createdAt");
                        boolean isMe = sid != null && sid.equals(myUid);

                        if (initialMsgSnapshotLoaded && !isMe && !isDeletedAll && !notifiedMessageIds.contains(doc.getId())) {
                            notifiedMessageIds.add(doc.getId());
                            showIncomingMessageNotification(chatId, friendName, mt);
                        }

                        if (cr != null && !dayFmt.format(cr).equals(lastDay)) {
                            lastDay = dayFmt.format(cr);
                            TextView pill = text(lastDay, 11, BLACK); pill.setPadding(14, 4, 14, 4);
                            GradientDrawable pBg = new GradientDrawable(); pBg.setColor(WHITE); pBg.setCornerRadius(20); pill.setBackground(pBg);
                            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, -2); pLp.gravity = Gravity.CENTER_HORIZONTAL; pLp.setMargins(0, 8, 0, 8);
                            msgs.addView(pill, pLp);
                        }
                        LinearLayout bubble = new LinearLayout(this); bubble.setOrientation(LinearLayout.VERTICAL); bubble.setPadding(18, 12, 18, 10);
                        GradientDrawable bBg = new GradientDrawable();
                        bBg.setColor(isMe ? WHITE : Color.rgb(20, 20, 20));
                        if (!isMe) bBg.setStroke(1, WHITE);
                        float r = 26f, s = 6f;
                        bBg.setCornerRadii(isMe ? new float[]{r, r, r, r, s, s, r, r} : new float[]{r, r, r, r, r, r, s, s});
                        bubble.setBackground(bBg);
                        int msgColor = isDeletedAll ? Color.rgb(130, 130, 130) : (isMe ? BLACK : WHITE);
                        bubble.addView(text(mt, 15, msgColor));
                        String meta = (cr != null ? timeFmt.format(cr) : "") + (isMe && !isDeletedAll ? "  ✓✓" : "");
                        if (!meta.isEmpty()) { TextView st = text(meta, 10, isMe ? Color.rgb(60, 60, 60) : Color.rgb(180, 180, 180)); st.setGravity(Gravity.END); bubble.addView(st); }
                        if (!isDeletedAll) { final DocumentSnapshot md = doc; bubble.setOnLongClickListener(v -> { confirmDeleteMessage(chatId, md); return true; }); }
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMargins(6, 5, 6, 5); lp.gravity = isMe ? Gravity.END : Gravity.START;
                        msgs.addView(bubble, lp);
                    }
                    initialMsgSnapshotLoaded = true;
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                });
        openPage(scrollPage(page));
    }

    private void showData() {
        currentTab = "Data"; clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        LinearLayout page = column(); page.addView(heading("NETWORK SPEED"));
        LinearLayout box = card(); box.setBackground(accentCard(CYAN)); box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(text("LIVE TRAFFIC & GOAL METER", 15, CYAN));
        dataSpeedMeter = new SpeedMeterView(this);
        dataSpeedMeter.setGoalKBps(goalKBps);
        int gs = (int) (getResources().getDisplayMetrics().density * 235);
        box.addView(dataSpeedMeter, new LinearLayout.LayoutParams(gs, gs));
        downloadView = heading("Download: 0.00 KB/s"); uploadView = heading("Upload: 0.00 KB/s");
        box.addView(downloadView); box.addView(uploadView); page.addView(box);
        page.addView(text("Approximate device network traffic. Not an ISP speed test.", 13, MUTED));
        openPage(scrollPage(page)); updateSpeed();
    }

    private void syncSpeedViews() {
        if (homeSpeedMeter != null) { homeSpeedMeter.setGoalKBps(goalKBps); homeSpeedMeter.setSpeedKBps(latestDownKB, latestUpKB); }
        if (dataSpeedMeter != null) { dataSpeedMeter.setGoalKBps(goalKBps); dataSpeedMeter.setSpeedKBps(latestDownKB, latestUpKB); }
        if (downloadView != null) downloadView.setText(String.format(Locale.US, "Down: %.2f KB/s", latestDownKB));
        if (uploadView != null) uploadView.setText(String.format(Locale.US, "Up: %.2f KB/s", latestUpKB));
    }

    private void updateSpeed() {
        long rx = TrafficStats.getTotalRxBytes(), tx = TrafficStats.getTotalTxBytes();
        if (rx < 0 || tx < 0) return;
        latestDownKB = Math.max(0, rx - lastRx) / 2048.0; latestUpKB = Math.max(0, tx - lastTx) / 2048.0;
        lastRx = rx; lastTx = tx; syncSpeedViews();
    }

    private String getNetworkName() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Unknown"; NetworkInfo info = cm.getActiveNetworkInfo();
            if (info == null || !info.isConnected()) return "Not Connected";
            if (info.getType() == ConnectivityManager.TYPE_WIFI) return "Connected via Wi-Fi";
            if (info.getType() == ConnectivityManager.TYPE_MOBILE) return "Connected via Mobile Data";
            return "Connected";
        } catch (Exception e) { return "Network unavailable"; }
    }

    private void showProfile() {
        currentTab = "Profile"; clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        LinearLayout page = column(); page.addView(heading("MY PROFILE"));
        LinearLayout box = card(); box.setBackground(accentCard(GOLD));
        box.addView(makeAvatar(profilePhoto, 120)); box.addView(text(profileName, 23, WHITE)); box.addView(text("Member ID: " + memberId, 14, GOLD));
        FirebaseUser u = auth.getCurrentUser(); if (u != null && u.getEmail() != null) box.addView(text(u.getEmail(), 14, MUTED));
        page.addView(box);
        Button photo = buttonColored("CHANGE PROFILE PHOTO", GOLD); photo.setOnClickListener(v -> chooseProfilePhoto());
        Button name = buttonColored("CHANGE PROFILE NAME", BLUE); name.setOnClickListener(v -> showNameDialog());
        Button logout = buttonColored("LOG OUT", ROSE); logout.setOnClickListener(v -> { clearListeners(); auth.signOut(); profileName = "User"; memberId = ""; profilePhoto = ""; showLogin(); });
        page.addView(photo); page.addView(name); page.addView(logout); openPage(scrollPage(page));
    }

    private void showNameDialog() {
        EditText input = edit("Enter new name"); input.setText(profileName);
        new AlertDialog.Builder(this).setTitle("Change Profile Name").setView(input)
                .setPositiveButton("SAVE", (d, w) -> {
                    String nn = input.getText().toString().trim(); if (nn.isEmpty()) { toast("Name cannot be empty"); return; }
                    FirebaseUser u = auth.getCurrentUser(); if (u == null) return;
                    db.collection("users").document(u.getUid()).update("name", nn)
                            .addOnSuccessListener(v -> { profileName = nn; toast("Profile updated"); showProfile(); })
                            .addOnFailureListener(e -> toast("Update failed: " + e.getMessage()));
                }).setNegativeButton("CANCEL", null).show();
    }
        private class SpeedMeterView extends View {
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG), needle = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double speedKBps = 0, meterGoalKBps = 1024.0;
        public SpeedMeterView(Context c) { super(c); arc.setStyle(Paint.Style.STROKE); arc.setStrokeCap(Paint.Cap.ROUND); needle.setStrokeCap(Paint.Cap.ROUND); tp.setTextAlign(Paint.Align.CENTER); }
        public void setGoalKBps(double goal) { meterGoalKBps = Math.max(64.0, goal); invalidate(); }
        public void setSpeedKBps(double d, double u) { speedKBps = Math.max(d, u); invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f + 10f, r = Math.min(w, h) * 0.36f, st = Math.max(14f, r * 0.17f);
            RectF ov = new RectF(cx - r, cy - r, cx + r, cy + r);
            arc.setStrokeWidth(st); arc.setColor(Color.rgb(28, 39, 68)); canvas.drawArc(ov, 135f, 270f, false, arc);
            float ratio = (float) Math.min(1.0, speedKBps / meterGoalKBps);
            float sw = 270f * ratio;
            arc.setShader(new SweepGradient(cx, cy, new int[]{CYAN, EMERALD, BLUE, GOLD, ROSE}, null)); canvas.drawArc(ov, 135f, sw, false, arc); arc.setShader(null);
            double goalRad = Math.toRadians(135.0 + 270.0);
            needle.setColor(GOLD);
            canvas.drawCircle(cx + (float) (Math.cos(goalRad) * (r + st * 0.55f)), cy + (float) (Math.sin(goalRad) * (r + st * 0.55f)), 7f, needle);
            double rad = Math.toRadians(135.0 + sw);
            needle.setColor(WHITE); needle.setStrokeWidth(6f);
            canvas.drawLine(cx, cy, cx + (float) (Math.cos(rad) * (r - st * 0.45f)), cy + (float) (Math.sin(rad) * (r - st * 0.45f)), needle);
            needle.setColor(EMERALD); canvas.drawCircle(cx, cy, 11f, needle);
            tp.setColor(WHITE); tp.setTypeface(Typeface.DEFAULT_BOLD); tp.setTextSize(r * 0.28f);
            canvas.drawText(speedKBps >= 1024 ? String.format(Locale.US, "%.1f MB/s", speedKBps / 1024.0) : String.format(Locale.US, "%.0f KB/s", speedKBps), cx, cy + r * 0.62f, tp);
            int pct = (int) Math.round(ratio * 100.0);
            tp.setColor(pct >= 100 ? EMERALD : GOLD); tp.setTextSize(r * 0.15f);
            canvas.drawText("GOAL " + pct + "%", cx, cy + r * 0.90f, tp);
        }
    }

    private void showGames() {
        currentTab = "Games"; clearListeners(); bottomNavigation.setVisibility(View.VISIBLE); setupNavigation();
        LinearLayout page = column(); page.addView(heading("MINI GAMES")); page.addView(text("Next-level arcade & offline arena", 14, MUTED));
        addGameCard(page, "🏎 CAR RACING", "Detailed cars, alloy wheels, spoilers & sparks", 1, ROSE);
        addGameCard(page, "🎯 TARGET SHOOTER", "Clamped moving targets with combo streaks", 2, GOLD);
        addGameCard(page, "🧱 BRICK BREAKER", "Neon blocks, angle physics & combo score", 3, CYAN);
        addGameCard(page, "🏃 ENDLESS RUNNER", "Human runner vs Car, Bike, Cone & Barrier", 4, EMERALD);
        addGameCard(page, "⭕ TIC TAC TOE", "Win-line glow, scoreboard & instant rematch", 5, PURPLE);
        openPage(scrollPage(page));
    }

    private void addGameCard(LinearLayout p, String title, String desc, int game, int accent) {
        LinearLayout box = card(); box.setBackground(accentCard(accent));
        box.addView(text(title, 20, WHITE)); box.addView(text(desc, 13, MUTED));
        Button play = buttonColored("PLAY NOW", accent); play.setOnClickListener(v -> openGame(game)); box.addView(play);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, 12); p.addView(box, lp);
    }

    private void openGame(int game) {
        clearListeners(); contentFrame.removeAllViews();
        if (game == 5) { openTicTacToe(); return; }
        String name = game == 2 ? "Target Game" : game == 3 ? "Brick Breaker" : game == 4 ? "Endless Runner" : "Car Racing";
        contentFrame.addView(new MiniGameView(this, name), new FrameLayout.LayoutParams(-1, -1));
    }

    private void openTicTacToe() {
        LinearLayout page = column(), hdr = new LinearLayout(this); hdr.setGravity(Gravity.CENTER_VERTICAL);
        Button back = buttonColored("←", PURPLE); back.setOnClickListener(v -> showGames()); hdr.addView(back); hdr.addView(heading("  TIC TAC TOE")); page.addView(hdr);
        LinearLayout sb = card(); sb.setBackground(accentCard(PURPLE)); sb.setOrientation(LinearLayout.HORIZONTAL);
        TextView sx = text("X: " + tttScoreX, 16, CYAN), sd = text("Draws: " + tttDraws, 16, MUTED), so = text("O: " + tttScoreO, 16, GOLD);
        sb.addView(sx, new LinearLayout.LayoutParams(0, -2, 1)); sb.addView(sd, new LinearLayout.LayoutParams(0, -2, 1)); sb.addView(so, new LinearLayout.LayoutParams(0, -2, 1)); page.addView(sb);
        TextView status = heading("Player X Turn"); page.addView(status);
        final String[] board = new String[9]; Arrays.fill(board, ""); final Button[] cells = new Button[9]; final boolean[] xTurn = {true}, fin = {false};
        LinearLayout grid = new LinearLayout(this); grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 3; c++) {
                final int idx = r * 3 + c; Button cell = buttonColored("", CARD_ELEVATED); cell.setTextSize(28); cells[idx] = cell;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 140, 1); lp.setMargins(6, 6, 6, 6); row.addView(cell, lp);
                cell.setOnClickListener(v -> {
                    if (fin[0] || !board[idx].isEmpty()) return;
                    board[idx] = xTurn[0] ? "X" : "O"; cell.setText(board[idx]); cell.setTextColor(xTurn[0] ? CYAN : GOLD);
                    int[] wl = checkWinnerLine(board);
                    if (wl != null) {
                        String w = board[wl[0]]; status.setText("Winner: " + w + "!");
                        for (int i : wl) cells[i].setBackground(rounded(EMERALD));
                        if ("X".equals(w)) tttScoreX++; else tttScoreO++;
                        sx.setText("X: " + tttScoreX); so.setText("O: " + tttScoreO); fin[0] = true;
                    } else if (isDraw(board)) { status.setText("Draw!"); tttDraws++; sd.setText("Draws: " + tttDraws); fin[0] = true; }
                    else { xTurn[0] = !xTurn[0]; status.setText(xTurn[0] ? "Player X Turn" : "Player O Turn"); }
                });
            }
            grid.addView(row);
        }
        page.addView(grid);
        Button restart = buttonColored("RESTART GAME", PURPLE);
        restart.setOnClickListener(v -> { Arrays.fill(board, ""); for (Button b : cells) { b.setText(""); b.setBackground(rounded(CARD_ELEVATED)); } xTurn[0] = true; fin[0] = false; status.setText("Player X Turn"); });
        page.addView(restart); openPage(page);
    }

    private int[] checkWinnerLine(String[] b) {
        int[][] lines = {{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
        for (int[] l : lines) if (!b[l[0]].isEmpty() && b[l[0]].equals(b[l[1]]) && b[l[1]].equals(b[l[2]])) return l;
        return null;
    }

    private boolean isDraw(String[] b) { for (String v : b) if (v.isEmpty()) return false; return true; }

    private class MiniGameView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String game; private final Random random = new Random();
        private int score = 0, combo = 1, lives = 3, jumpsUsed = 0, obstacleType = 0;
        private boolean gameOver = false, isJumping = false;
        private float playerX, targetX = 200, targetY = 240, roadScroll = 0, carSpeed = 11f, runCycle = 0f;
        private float targetRadius = 38f, targetVX = 6.5f, hitRingAlpha = 0f, runnerYOffset = 0, runnerVY = 0;
        private float ballX = 200, ballY = 200, ballDX = 8.5f, ballDY = 8.5f, paddleX = 150;
        private final ArrayList<RectF> bricks = new ArrayList<>(); private final ArrayList<Integer> brickColors = new ArrayList<>();
        private static class Spark { float x, y, vx, vy, life; int color; }
        private final ArrayList<Spark> sparks = new ArrayList<>();
        private final Handler gameHandler = new Handler(Looper.getMainLooper()); private final Runnable gameLoop;

        public MiniGameView(Context c, String g) {
            super(c); game = g; setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            gameLoop = new Runnable() { @Override public void run() { if (!isAttachedToWindow()) return; if (!gameOver) { updateGame(); invalidate(); gameHandler.postDelayed(this, 20); } } };
        }

        private void spawnSparks(float x, float y, int color, int count) {
            for (int i = 0; i < count; i++) {
                Spark s = new Spark(); s.x = x; s.y = y; double a = random.nextDouble() * Math.PI * 2; float sp = 2.5f + random.nextFloat() * 7.5f;
                s.vx = (float) (Math.cos(a) * sp); s.vy = (float) (Math.sin(a) * sp); s.life = 1f; s.color = color; sparks.add(s);
            }
        }

        private void startGame() {
            int w = Math.max(360, getWidth()), h = Math.max(640, getHeight());
            if (playerX == 0) playerX = w / 2f; paddleX = w / 2f; ballX = w / 2f; ballY = h * 0.55f;
            carSpeed = 11f; combo = 1; runnerYOffset = 0; runnerVY = 0; isJumping = false; jumpsUsed = 0; obstacleType = random.nextInt(4); sparks.clear();
            if ("Target Game".equals(game)) {
                targetRadius = 38f;
                targetX = Math.min(w - 80f, Math.max(80f, w * 0.5f));
                targetY = Math.min(h - 220f, Math.max(220f, h * 0.42f));
                targetVX = 6.5f;
            } else {
                targetX = w + 60f;
                targetY = 155f;
            }
            if ("Brick Breaker".equals(game)) {
                bricks.clear(); brickColors.clear(); int cols = 6; float gap = 8f, bw = (w - gap * (cols + 1)) / cols;
                int[] pal = {ROSE, GOLD, CYAN, PURPLE};
                for (int r = 0; r < 4; r++) for (int c = 0; c < cols; c++) { bricks.add(new RectF(gap + c * (bw + gap), 138 + r * 38, gap + (c + 1) * (bw + gap), 168 + r * 38)); brickColors.add(pal[r % pal.length]); }
            }
            gameHandler.removeCallbacks(gameLoop); gameHandler.post(gameLoop);
        }

        private void drawLabel(Canvas canvas, String v, float x, float y, int sz) { paint.setColor(WHITE); paint.setTextSize(sz); paint.setTypeface(Typeface.DEFAULT_BOLD); canvas.drawText(v, x, y, paint); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas); canvas.drawColor(BG);
            paint.setColor(CARD_ELEVATED); canvas.drawRoundRect(14, 14, getWidth() - 14, 104, 22, 22, paint);
            drawLabel(canvas, game + "  •  x" + combo, 28, 52, 22); drawLabel(canvas, "Score: " + score + "   Lives: " + lives, 28, 86, 17);
            if (gameOver) {
                paint.setColor(Color.argb(210, 9, 15, 32)); canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
                drawLabel(canvas, "GAME OVER", getWidth() * 0.22f, getHeight() / 2f - 15, 38); drawLabel(canvas, "Score: " + score, getWidth() * 0.30f, getHeight() / 2f + 35, 22);
                drawLabel(canvas, "Tap anywhere to restart", getWidth() * 0.22f, getHeight() / 2f + 80, 18); return;
            }
            if ("Car Racing".equals(game)) drawCar(canvas); else if ("Target Game".equals(game)) drawTarget(canvas);
            else if ("Brick Breaker".equals(game)) drawBricks(canvas); else if ("Endless Runner".equals(game)) drawRunner(canvas);
            for (Spark s : sparks) { paint.setColor(Color.argb((int) (s.life * 255), Color.red(s.color), Color.green(s.color), Color.blue(s.color))); canvas.drawCircle(s.x, s.y, 5f * s.life + 1.5f, paint); }
        }

        private void drawCar(Canvas canvas) {
            float w = getWidth(), h = getHeight(), rl = w * 0.14f, rr = w * 0.86f;
            paint.setColor(Color.rgb(22, 28, 42)); canvas.drawRoundRect(rl, 116, rr, h - 20, 26, 26, paint);
            paint.setColor(PURPLE); canvas.drawRect(rl - 6, 116, rl + 4, h - 20, paint); canvas.drawRect(rr - 4, 116, rr + 6, h - 20, paint);
            paint.setColor(Color.argb(185, 255, 255, 255)); float lw = (rr - rl) / 3f;
            for (int l = 1; l < 3; l++) { float lx = rl + l * lw; for (float y = 126 + (roadScroll % 74) - 74; y < h - 28; y += 74) canvas.drawRoundRect(lx - 4, y, lx + 4, y + 40, 4, 4, paint); }
            if (playerX == 0) playerX = w / 2f;
            drawDetailedCar(canvas, playerX, h - 122, BLUE, CYAN, true);
            drawDetailedCar(canvas, targetX, targetY, ROSE, GOLD, false);
        }

        private void drawDetailedCar(Canvas canvas, float cx, float cy, int bodyColor, int accentColor, boolean isPlayer) {
            float hw = 30f, hh = 54f;
            paint.setColor(Color.argb(110, 0, 0, 0)); canvas.drawRoundRect(cx - hw - 3, cy - hh + 8, cx + hw + 3, cy + hh + 10, 20, 20, paint);
            paint.setColor(Color.rgb(12, 14, 20));
            canvas.drawRoundRect(cx - hw - 5, cy - hh + 12, cx - hw + 3, cy - hh + 34, 4, 4, paint);
            canvas.drawRoundRect(cx + hw - 3, cy - hh + 12, cx + hw + 5, cy - hh + 34, 4, 4, paint);
            canvas.drawRoundRect(cx - hw - 5, cy + hh - 34, cx - hw + 3, cy + hh - 12, 4, 4, paint);
            canvas.drawRoundRect(cx + hw - 3, cy + hh - 34, cx + hw + 5, cy + hh - 12, 4, 4, paint);
            paint.setColor(bodyColor);
            canvas.drawRoundRect(cx - hw - 8, cy - 14, cx - hw, cy - 2, 4, 4, paint);
            canvas.drawRoundRect(cx + hw, cy - 14, cx + hw + 8, cy - 2, 4, 4, paint);
            canvas.drawRoundRect(cx - hw, cy - hh, cx + hw, cy + hh, 20, 20, paint);
            paint.setColor(Color.argb(160, 255, 255, 255)); canvas.drawRect(cx - 4, cy - hh + 6, cx + 4, cy - 22, paint);
            paint.setColor(Color.rgb(15, 23, 42)); canvas.drawRoundRect(cx - hw + 6, cy - 28, cx + hw - 6, cy + 28, 12, 12, paint);
            paint.setColor(accentColor); canvas.drawRoundRect(cx - hw + 10, cy - 16, cx + hw - 10, cy + 16, 9, 9, paint);
            if (isPlayer) { paint.setColor(WHITE); canvas.drawRoundRect(cx - hw + 2, cy + hh - 10, cx + hw - 2, cy + hh - 2, 4, 4, paint); }
            paint.setColor(isPlayer ? Color.rgb(254, 249, 195) : GOLD);
            canvas.drawRoundRect(cx - hw + 5, cy - hh + 2, cx - 9, cy - hh + 9, 3, 3, paint);
            canvas.drawRoundRect(cx + 9, cy - hh + 2, cx + hw - 5, cy - hh + 9, 3, 3, paint);
            paint.setColor(Color.rgb(255, 30, 66));
            canvas.drawRoundRect(cx - hw + 5, cy + hh - 9, cx - 9, cy + hh - 2, 3, 3, paint);
            canvas.drawRoundRect(cx + 9, cy + hh - 9, cx + hw - 5, cy + hh - 2, 3, 3, paint);
        }

        private void drawTarget(Canvas canvas) {
            if (hitRingAlpha > 0.05f) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6f); paint.setColor(Color.argb((int) (hitRingAlpha * 255), 45, 212, 191)); canvas.drawCircle(targetX, targetY, targetRadius + (1f - hitRingAlpha) * 40f, paint); paint.setStyle(Paint.Style.FILL); }
            paint.setColor(ROSE); canvas.drawCircle(targetX, targetY, targetRadius, paint);
            paint.setColor(GOLD); canvas.drawCircle(targetX, targetY, targetRadius * 0.65f, paint);
            paint.setColor(WHITE); canvas.drawCircle(targetX, targetY, targetRadius * 0.25f, paint);
        }

        private void drawBricks(Canvas canvas) {
            for (int i = 0; i < bricks.size(); i++) { paint.setColor(brickColors.get(i)); canvas.drawRoundRect(bricks.get(i), 8, 8, paint); }
            paint.setColor(GOLD); canvas.drawCircle(ballX, ballY, 13, paint);
            paint.setColor(CYAN); canvas.drawRoundRect(paddleX - 70, getHeight() - 115, paddleX + 70, getHeight() - 92, 14, 14, paint);
        }

        private void drawRunner(Canvas canvas) {
            float w = getWidth(), h = getHeight(), gy = h - 110;
            paint.setColor(Color.rgb(22, 34, 62)); canvas.drawRect(0, gy, w, h - 20, paint);
            paint.setColor(EMERALD); canvas.drawRect(0, gy, w, gy + 5, paint);
            paint.setColor(Color.argb(95, 255, 255, 255));
            for (float gx = -(roadScroll % 60); gx < w; gx += 60) canvas.drawRoundRect(gx, gy + 24, gx + 28, gy + 30, 4, 4, paint);

            float px = w * 0.24f, feetY = gy - runnerYOffset;
            drawHumanRunner(canvas, px, feetY, gy);

            if (obstacleType == 0) drawSideCarObstacle(canvas, targetX, gy);
            else if (obstacleType == 1) drawBikeObstacle(canvas, targetX, gy);
            else if (obstacleType == 2) drawConeObstacle(canvas, targetX, gy);
            else drawBarrierObstacle(canvas, targetX, gy);
        }

        private void drawHumanRunner(Canvas canvas, float cx, float feetY, float gy) {
            float shadowScale = Math.max(0.4f, 1f - (runnerYOffset / 220f));
            paint.setColor(Color.argb(95, 0, 0, 0));
            canvas.drawOval(new RectF(cx - 26 * shadowScale, gy - 5, cx + 26 * shadowScale, gy + 6), paint);
            float swing = isJumping ? 0.65f : (float) Math.sin(runCycle);
            float legA = swing * 18f, legB = -swing * 18f;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(BLUE); paint.setStrokeWidth(9f);
            canvas.drawLine(cx, feetY - 30, cx + legA, feetY - 4, paint);
            canvas.drawLine(cx, feetY - 30, cx + legB, feetY - 4, paint);
            paint.setColor(WHITE);
            canvas.drawCircle(cx + legA + 4, feetY - 2, 5.5f, paint);
            canvas.drawCircle(cx + legB + 4, feetY - 2, 5.5f, paint);
            paint.setColor(EMERALD);
            canvas.drawRoundRect(cx - 12, feetY - 62, cx + 12, feetY - 26, 10, 10, paint);
            paint.setColor(Color.rgb(253, 224, 171)); paint.setStrokeWidth(7f);
            canvas.drawLine(cx, feetY - 56, cx - legA * 0.9f, feetY - 36, paint);
            canvas.drawLine(cx, feetY - 56, cx - legB * 0.9f, feetY - 36, paint);
            canvas.drawCircle(cx, feetY - 76, 13f, paint);
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawArc(new RectF(cx - 13, feetY - 89, cx + 13, feetY - 66), 180, 180, true, paint);
            canvas.drawCircle(cx + 5, feetY - 76, 2.2f, paint);
        }

        private void drawSideCarObstacle(Canvas canvas, float cx, float gy) {
            paint.setColor(Color.rgb(15, 23, 42)); canvas.drawCircle(cx - 24, gy - 12, 12f, paint); canvas.drawCircle(cx + 24, gy - 12, 12f, paint);
            paint.setColor(ROSE); canvas.drawRoundRect(cx - 42, gy - 34, cx + 42, gy - 12, 10, 10, paint);
            paint.setColor(CYAN); canvas.drawRoundRect(cx - 22, gy - 50, cx + 18, gy - 32, 8, 8, paint);
            paint.setColor(GOLD); canvas.drawCircle(cx - 42, gy - 24, 4.5f, paint);
        }

        private void drawBikeObstacle(Canvas canvas, float cx, float gy) {
            paint.setColor(Color.rgb(15, 23, 42)); canvas.drawCircle(cx - 20, gy - 14, 14f, paint); canvas.drawCircle(cx + 20, gy - 14, 14f, paint);
            paint.setColor(CYAN); canvas.drawCircle(cx - 20, gy - 14, 6f, paint); canvas.drawCircle(cx + 20, gy - 14, 6f, paint);
            paint.setStrokeWidth(6f); paint.setColor(ROSE);
            canvas.drawLine(cx - 20, gy - 14, cx - 2, gy - 34, paint); canvas.drawLine(cx - 2, gy - 34, cx + 18, gy - 32, paint);
            canvas.drawLine(cx + 18, gy - 32, cx + 20, gy - 14, paint);
            paint.setColor(WHITE); canvas.drawLine(cx - 18, gy - 44, cx - 10, gy - 36, paint);
            paint.setColor(GOLD); canvas.drawCircle(cx - 24, gy - 34, 5f, paint);
        }

        private void drawConeObstacle(Canvas canvas, float cx, float gy) {
            Path p = new Path(); p.moveTo(cx, gy - 48); p.lineTo(cx - 20, gy); p.lineTo(cx + 20, gy); p.close();
            paint.setColor(Color.rgb(249, 115, 22)); canvas.drawPath(p, paint);
            paint.setColor(WHITE); canvas.drawRect(cx - 11, gy - 22, cx + 11, gy - 14, paint);
            paint.setColor(Color.rgb(15, 23, 42)); canvas.drawRoundRect(cx - 24, gy - 6, cx + 24, gy, 4, 4, paint);
        }

        private void drawBarrierObstacle(Canvas canvas, float cx, float gy) {
            paint.setColor(GOLD); canvas.drawRoundRect(cx - 24, gy - 42, cx + 24, gy - 16, 6, 6, paint);
            paint.setColor(Color.rgb(15, 23, 42)); canvas.drawRect(cx - 18, gy - 16, cx - 12, gy, paint); canvas.drawRect(cx + 12, gy - 16, cx + 18, gy, paint);
            paint.setColor(ROSE); canvas.drawRect(cx - 18, gy - 34, cx - 6, gy - 24, paint); canvas.drawRect(cx + 6, gy - 34, cx + 18, gy - 24, paint);
        }

        private void updateGame() {
            for (int i = sparks.size() - 1; i >= 0; i--) { Spark s = sparks.get(i); s.x += s.vx; s.y += s.vy; s.life -= 0.06f; if (s.life <= 0) sparks.remove(i); }
            if (hitRingAlpha > 0) hitRingAlpha = Math.max(0f, hitRingAlpha - 0.07f);
            if ("Car Racing".equals(game)) {
                roadScroll += carSpeed * 1.6f; targetY += carSpeed;
                float rl = getWidth() * 0.14f, rr = getWidth() * 0.86f, lw = (rr - rl) / 3f;
                if (targetY > getHeight() - 30) { spawnSparks(targetX, getHeight() - 50, CYAN, 8); targetY = 155f; targetX = rl + random.nextInt(3) * lw + lw / 2f; score += combo; combo = Math.min(12, combo + 1); carSpeed = Math.min(24f, carSpeed + 0.45f); }
                if (Math.abs(playerX - targetX) < 48 && targetY > getHeight() - 200 && targetY < getHeight() - 55) { spawnSparks(playerX, getHeight() - 120, ROSE, 20); lives--; combo = 1; targetY = 155f; targetX = rl + random.nextInt(3) * lw + lw / 2f; if (lives <= 0) gameOver = true; }
            } else if ("Target Game".equals(game)) {
                float padX = targetRadius + 24f, minY = 175f + targetRadius, maxY = Math.max(minY + 40f, getHeight() - 150f - targetRadius);
                targetX += targetVX;
                if (targetX < padX) { targetX = padX; targetVX = Math.abs(targetVX); }
                if (targetX > getWidth() - padX) { targetX = getWidth() - padX; targetVX = -Math.abs(targetVX); }
                targetY = Math.min(maxY, Math.max(minY, targetY));
            } else if ("Brick Breaker".equals(game)) {
                ballX += ballDX; ballY += ballDY;
                if (ballX < 14 || ballX > getWidth() - 14) ballDX = -ballDX; if (ballY < 118) ballDY = Math.abs(ballDY);
                if (ballY > getHeight() - 130 && ballX >= paddleX - 74 && ballX <= paddleX + 74) { ballDX = ((ballX - paddleX) / 74f) * 12f; ballDY = -Math.abs(ballDY); score += combo; }
                if (ballY > getHeight()) { lives--; combo = 1; ballX = getWidth() / 2f; ballY = getHeight() * 0.55f; ballDY = -8.5f; if (lives <= 0) gameOver = true; }
                for (int i = bricks.size() - 1; i >= 0; i--) if (bricks.get(i).contains(ballX, ballY)) { spawnSparks(ballX, ballY, brickColors.get(i), 10); bricks.remove(i); brickColors.remove(i); ballDY = -ballDY; score += 5 * combo; combo = Math.min(10, combo + 1); break; }
                if (bricks.isEmpty()) gameOver = true;
            } else if ("Endless Runner".equals(game)) {
                roadScroll += carSpeed * 1.4f; runCycle += 0.38f;
                if (isJumping) { runnerYOffset += runnerVY; runnerVY -= 1.65f; if (runnerYOffset <= 0) { runnerYOffset = 0; runnerVY = 0; isJumping = false; jumpsUsed = 0; } }
                targetX -= carSpeed;
                if (targetX < -50) { targetX = getWidth() + 40 + random.nextInt(180); obstacleType = random.nextInt(4); score += combo; combo = Math.min(10, combo + 1); carSpeed = Math.min(20f, carSpeed + 0.35f); }
                if (Math.abs(getWidth() * 0.24f - targetX) < 42 && runnerYOffset < 46) { spawnSparks(getWidth() * 0.24f, getHeight() - 140, GOLD, 16); lives--; combo = 1; targetX = getWidth() + 90; obstacleType = random.nextInt(4); if (lives <= 0) gameOver = true; }
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            if (gameOver) { if (e.getAction() == MotionEvent.ACTION_DOWN) { score = 0; combo = 1; lives = 3; gameOver = false; startGame(); invalidate(); } return true; }
            if ("Car Racing".equals(game) && (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE)) { playerX = Math.max(getWidth() * 0.14f + 32f, Math.min(getWidth() * 0.86f - 32f, x)); invalidate(); }
            else if ("Target Game".equals(game) && e.getAction() == MotionEvent.ACTION_DOWN) {
                if (Math.hypot(x - targetX, y - targetY) <= targetRadius + 24f) {
                    spawnSparks(targetX, targetY, CYAN, 14); hitRingAlpha = 1f; score += 10 * combo; combo = Math.min(10, combo + 1);
                    targetRadius = Math.max(20f, targetRadius - 1.5f);
                    float padX = targetRadius + 28f, minY = 185f + targetRadius, maxY = Math.max(minY + 40f, getHeight() - 160f - targetRadius);
                    targetX = padX + random.nextFloat() * Math.max(1f, getWidth() - padX * 2f);
                    targetY = minY + random.nextFloat() * Math.max(1f, maxY - minY);
                } else { lives--; combo = 1; if (lives <= 0) gameOver = true; }
                invalidate();
            } else if ("Brick Breaker".equals(game) && (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE)) { paddleX = Math.max(74, Math.min(getWidth() - 74, x)); invalidate(); }
            else if ("Endless Runner".equals(game) && e.getAction() == MotionEvent.ACTION_DOWN && jumpsUsed < 2) { isJumping = true; jumpsUsed++; runnerVY = 23f; spawnSparks(getWidth() * 0.24f, getHeight() - 135 - runnerYOffset, EMERALD, 8); invalidate(); }
            return true;
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(this::startGame); }
        @Override protected void onDetachedFromWindow() { gameHandler.removeCallbacks(gameLoop); super.onDetachedFromWindow(); }
    }
}
