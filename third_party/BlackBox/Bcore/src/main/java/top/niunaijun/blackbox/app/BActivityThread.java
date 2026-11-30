package top.niunaijun.blackbox.app;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.app.Service;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.content.res.Resources;
import android.os.Binder;
import android.os.Build;
import android.os.ConditionVariable;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.RemoteException;
import android.os.StrictMode;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.WebView;

import java.io.File;
import java.lang.reflect.Method;
import java.security.Security;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import black.android.app.ActivityThreadAppBindDataContext;
import black.android.app.BRActivity;
import black.android.app.BRActivityManagerNative;
import black.android.app.BRActivityThread;
import black.android.app.BRActivityThreadActivityClientRecord;
import black.android.app.BRActivityThreadAppBindData;
import black.android.app.BRActivityThreadNMR1;
import black.android.app.BRActivityThreadQ;
import black.android.app.BRContextImpl;
import black.android.app.BRLoadedApk;
import black.android.app.BRService;
import black.android.app.LoadedApk;
import black.android.content.BRBroadcastReceiver;
import black.android.content.BRContentProviderClient;
import black.android.content.res.BRCompatibilityInfo;
import black.android.graphics.BRCompatibility;
import black.android.security.net.config.BRNetworkSecurityConfigProvider;
import black.com.android.internal.content.BRReferrerIntent;
import black.dalvik.system.BRVMRuntime;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.AppLifecycleCallback;
import top.niunaijun.blackbox.app.dispatcher.AppServiceDispatcher;
import top.niunaijun.blackbox.core.CrashHandler;
import top.niunaijun.blackbox.core.IBActivityThread;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.core.NativeCore;
import top.niunaijun.blackbox.core.env.VirtualRuntime;
import top.niunaijun.blackbox.core.system.user.BUserHandle;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.entity.am.ReceiverData;

import top.niunaijun.blackbox.fake.delegate.AppInstrumentation;
import top.niunaijun.blackbox.fake.delegate.ContentProviderDelegate;

import top.niunaijun.blackbox.fake.hook.HookManager;
import top.niunaijun.blackbox.fake.service.HCallbackProxy;
import top.niunaijun.blackbox.utils.Reflector;
import top.niunaijun.blackbox.utils.SafeContextWrapper;
import top.niunaijun.blackbox.utils.GlobalContextWrapper;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackbox.utils.compat.ActivityManagerCompat;
import top.niunaijun.blackbox.utils.compat.BuildCompat;
import top.niunaijun.blackbox.utils.compat.ContextCompat;
import top.niunaijun.blackbox.utils.compat.StrictModeCompat;
import top.niunaijun.blackbox.core.system.JarManager;


public class BActivityThread extends IBActivityThread.Stub {
    // Retained until process death; closing it after bind would permit another live owner.
    private final top.niunaijun.blackbox.utils.WebViewDirectoryLease.ProcessOwner webViewDirectoryOwner =
            new top.niunaijun.blackbox.utils.WebViewDirectoryLease.ProcessOwner();
    public static final String TAG = "BActivityThread";

    private static BActivityThread sBActivityThread;
    private AppBindData mBoundApplication;
    private Application mInitialApplication;
    private AppConfig mAppConfig;
    private final List<ProviderInfo> mProviders = new ArrayList<>();
    private final Handler mH = BlackBoxCore.get().getHandler();
    private static final Object mConfigLock = new Object();

    public static boolean isThreadInit() {
        return sBActivityThread != null;
    }

    public static BActivityThread currentActivityThread() {
        if (sBActivityThread == null) {
            synchronized (BActivityThread.class) {
                if (sBActivityThread == null) {
                    sBActivityThread = new BActivityThread();
                }
            }
        }
        return sBActivityThread;
    }

    public static AppConfig getAppConfig() {
        synchronized (mConfigLock) {
            return currentActivityThread().mAppConfig;
        }
    }

    public static List<ProviderInfo> getProviders() {
        return currentActivityThread().mProviders;
    }

    public static String getAppProcessName() {
        if (getAppConfig() != null) {
            return getAppConfig().processName;
        } else if (currentActivityThread().mBoundApplication != null) {
            return currentActivityThread().mBoundApplication.processName;
        } else {
            return null;
        }
    }

    public static String getAppPackageName() {
        if (getAppConfig() != null) {
            return getAppConfig().packageName;
        } else if (currentActivityThread().mInitialApplication != null) {
            return currentActivityThread().mInitialApplication.getPackageName();
        } else {
            return null;
        }
    }

    public static Application getApplication() {
        return currentActivityThread().mInitialApplication;
    }

    public static int getAppPid() {
        return getAppConfig() == null ? -1 : getAppConfig().bpid;
    }

    public static int getBUid() {
        return getAppConfig() == null ? BUserHandle.AID_APP_START : getAppConfig().buid;
    }

    public static int getBAppId() {
        return BUserHandle.getAppId(getBUid());
    }

    public static int getCallingBUid() {
        return getAppConfig() == null ? BlackBoxCore.getHostUid() : getAppConfig().callingBUid;
    }

    public static int getUid() {
        return getAppConfig() == null ? -1 : getAppConfig().uid;
    }

    public static int getUserId() {
        return getAppConfig() == null ? 0 : getAppConfig().userId;
    }

    @Override public void startSupportDiagnostics(String packageName, String sessionId) {
        top.niunaijun.blackbox.utils.SupportProcessRecorder.observe(packageName, sessionId,
                top.niunaijun.blackbox.utils.SupportProcessRecorder.Role.shared_helper);
    }

    public void initProcess(AppConfig appConfig) {
        synchronized (mConfigLock) {
            if (this.mAppConfig != null && !this.mAppConfig.packageName.equals(appConfig.packageName)) {
                
                throw new RuntimeException("reject init process: " + appConfig.processName + ", this process is : " + this.mAppConfig.processName);
            }
            this.mAppConfig = appConfig;
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.attach(appConfig.packageName);
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("guest_process_initialized");
            IBinder iBinder = asBinder();
            try {
                iBinder.linkToDeath(new DeathRecipient() {
                    @Override
                    public void binderDied() {
                        synchronized (mConfigLock) {
                            try {
                                iBinder.linkToDeath(this, 0);
                            } catch (RemoteException ignored) {
                            }
                            mAppConfig = null;
                        }
                    }
                }, 0);
            } catch (RemoteException e) {
                e.printStackTrace();
            }
        }
    }

    public boolean isInit() {
        return mBoundApplication != null;
    }

    public Service createService(ServiceInfo serviceInfo, IBinder token) {
        if (!BActivityThread.currentActivityThread().isInit()) {
            BActivityThread.currentActivityThread().bindApplication(serviceInfo.packageName, serviceInfo.processName);
        }
        ClassLoader classLoader = BRLoadedApk.get(mBoundApplication.info).getClassLoader();
        Service service;
        try {
            service = (Service) classLoader.loadClass(serviceInfo.name).newInstance();
        } catch (ClassNotFoundException e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services class not found, skipping: " + serviceInfo.name);
                return null;
            }
            e.printStackTrace();
            Slog.e(TAG, "Unable to instantiate service " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            Slog.e(TAG, "Unable to instantiate service " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        }

        try {
            Context context = BlackBoxCore.getContext().createPackageContext(
                    serviceInfo.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
            );
            BRContextImpl.get(context).setOuterContext(service);
            BRService.get(service).attach(
                    context,
                    BlackBoxCore.mainThread(),
                    serviceInfo.name,
                    token,
                    mInitialApplication,
                    BRActivityManagerNative.get().getDefault()
            );
            ContextCompat.fix(context);
            service.onCreate();
            return service;
        } catch (Exception e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services service creation failed, skipping: " + serviceInfo.name);
                return null;
            }
            Slog.w(TAG, "Service creation failed, but continuing: " + serviceInfo.name + " - " + e.getMessage());
            return null;
        }
    }

    public JobService createJobService(ServiceInfo serviceInfo) {
        if (!BActivityThread.currentActivityThread().isInit()) {
            BActivityThread.currentActivityThread().bindApplication(serviceInfo.packageName, serviceInfo.processName);
        }
        ClassLoader classLoader = BRLoadedApk.get(mBoundApplication.info).getClassLoader();
        JobService service;
        try {
            service = (JobService) classLoader.loadClass(serviceInfo.name).newInstance();
        } catch (ClassNotFoundException e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services JobService class not found, skipping: " + serviceInfo.name);
                return null;
            }
            e.printStackTrace();
            Slog.e(TAG, "Unable to create JobService " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            Slog.e(TAG, "Unable to create JobService " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        }

        try {
            Context context = BlackBoxCore.getContext().createPackageContext(
                    serviceInfo.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
            );
            BRContextImpl.get(context).setOuterContext(service);
            BRService.get(service).attach(
                    context,
                    BlackBoxCore.mainThread(),
                    serviceInfo.name,
                    BActivityThread.currentActivityThread().getActivityThread(),
                    mInitialApplication,
                    BRActivityManagerNative.get().getDefault()
            );
            ContextCompat.fix(context);
            service.onCreate();
            service.onBind(null);
            return service;
        } catch (Exception e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services JobService creation failed, skipping: " + serviceInfo.name);
                return null;
            }
            Slog.w(TAG, "JobService creation failed, but continuing: " + serviceInfo.name + " - " + e.getMessage());
            return null;
        }
    }

    public void bindApplication(final String packageName, final String processName) {
        top.niunaijun.blackbox.utils.LaunchSessionRecorder.attach(packageName);
        top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_started");
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final ConditionVariable conditionVariable = new ConditionVariable();
            BlackBoxCore.get().getHandler().post(() -> {
                
                Object bindData = createBindApplicationData(packageName, processName);
                handleBindApplication(packageName, processName);
                conditionVariable.open();
            });
            conditionVariable.block();
        } else {
            
            Object bindData = createBindApplicationData(packageName, processName);
            handleBindApplication(packageName, processName);
        }
    }
    
    
    private Object createBindApplicationData(String packageName, String processName) {
        try {
            
            PackageInfo packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(packageName, PackageManager.GET_PROVIDERS, getUserId());
            ApplicationInfo applicationInfo = packageInfo.applicationInfo;
            
            
            
            return new Object() {
                public ApplicationInfo getInfo() { return applicationInfo; }
                public List<ProviderInfo> getProviders() { 
                    return packageInfo.providers != null ? Arrays.asList(packageInfo.providers) : new ArrayList<>();
                }
            };
        } catch (Exception e) {
            Slog.e(TAG, "Error creating bind application data", e);
            
            return new Object() {
                public ApplicationInfo getInfo() { return null; }
                public List<ProviderInfo> getProviders() { return new ArrayList<>(); }
            };
        }
    }

    public synchronized void handleBindApplication(String packageName, String processName) {
        if (isInit())
            return;
        try {
            CrashHandler.create();
        } catch (Throwable ignored) {
        }

        int virtualUserId = BActivityThread.getUserId();
        int hostUserId = BlackBoxCore.getHostUserId();
        PackageInfo packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(
                packageName,
                PackageManager.GET_PROVIDERS,
                virtualUserId
        );
        if (packageInfo == null && hostUserId != virtualUserId) {
            packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(
                    packageName,
                    PackageManager.GET_PROVIDERS,
                    hostUserId
            );
        }
        if (packageInfo == null && virtualUserId != 0) {
            packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(
                    packageName,
                    PackageManager.GET_PROVIDERS,
                    0
            );
        }
        if (packageInfo == null || packageInfo.applicationInfo == null) {
            Slog.e(TAG, "handleBindApplication: PackageInfo is null for pkg=" + packageName
                    + ", vUserId=" + virtualUserId + ", hostUserId=" + hostUserId);
            return;
        }

        ApplicationInfo applicationInfo = packageInfo.applicationInfo;
        if (TextUtils.isEmpty(applicationInfo.processName)) {
            applicationInfo.processName = processName;
            Slog.i(TAG, "Restored missing guest ApplicationInfo.processName");
        }

        ensureApacheLegacyOnSharedLibraryPath(applicationInfo);
        if (packageInfo.providers == null) {
            packageInfo.providers = new ProviderInfo[]{};
        }
        mProviders.addAll(Arrays.asList(packageInfo.providers));

        Object boundApplication = BRActivityThread.get(BlackBoxCore.mainThread()).mBoundApplication();

        // In an identity shell the host and virtual guest deliberately share the exact package
        // name.  The per-process ClientConfiguration can be unavailable while an early service is
        // binding, so package identity is the reliable signal here.  Treating that process as a
        // regular guest makes createPackageContext() return null and crashes IOCore on boot.
        boolean samePackageGuest = packageName.equals(BlackBoxCore.getHostPkg());
        String identityShellApk = null;
        if (samePackageGuest) {
            try {
                identityShellApk = BlackBoxCore.getContext().getApplicationInfo().sourceDir;
            } catch (Throwable ignored) {
            }
            clearStaleUnityInitState(packageName);
            evictHostLoadedApk(packageName, applicationInfo.sourceDir);
        }

        Context packageContext = createPackageContext(applicationInfo);
        Object loadedApk = BRContextImpl.get(packageContext).mPackageInfo();
        BRLoadedApk.get(loadedApk)._set_mSecurityViolation(false);
        
        BRLoadedApk.get(loadedApk)._set_mApplicationInfo(applicationInfo);

        try {
            top.niunaijun.blackbox.utils.Reflector.with(loadedApk).field("mClassLoader").set(null);
        } catch (Throwable t) {
            Slog.w(TAG, "Failed to reset LoadedApk.mClassLoader: " + t.getMessage());
        }

        try {
            BRLoadedApk.get(loadedApk).getClassLoader();
        } catch (Throwable t) {
            Slog.w(TAG, "Failed to (re)create LoadedApk classloader: " + t.getMessage());
        }

        try {
            ClassLoader cl = BRLoadedApk.get(loadedApk).getClassLoader();
            if (samePackageGuest && identityShellApk != null) {
                // Game elements were created first, so appending the shell keeps guest classes
                // authoritative while retaining BlackBox proxy components for delayed callbacks.
                injectJarIntoClassLoader(cl, identityShellApk, BlackBoxCore.getContext());
                Slog.i(TAG, "Appended identity-shell classes behind same-package guest "
                        + packageName);
            }
            boolean hasApacheLegacy;
            try {
                Class.forName("org.apache.http.entity.InputStreamEntity", false, cl);
                hasApacheLegacy = true;
            } catch (Throwable ignored) {
                hasApacheLegacy = false;
            }

            if (!hasApacheLegacy) {
                String apacheLegacyJar = pickApacheLegacyJarPath();
                if (apacheLegacyJar != null) {
                    injectJarIntoClassLoader(cl, apacheLegacyJar, BlackBoxCore.getContext());
                    Slog.d(TAG, "Injected apache legacy jar for " + packageName);
                }
            }
        } catch (Throwable t) {
            Slog.w(TAG, "Apache legacy injection failed for " + packageName + ": " + t.getMessage());
        }

        int targetSdkVersion = applicationInfo.targetSdkVersion;
        if (targetSdkVersion < Build.VERSION_CODES.GINGERBREAD) {
            StrictMode.ThreadPolicy newPolicy = new StrictMode.ThreadPolicy.Builder(StrictMode.getThreadPolicy()).permitNetwork().build();
            StrictMode.setThreadPolicy(newPolicy);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (targetSdkVersion < Build.VERSION_CODES.N) {
                StrictModeCompat.disableDeathOnFileUriExposure();
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                top.niunaijun.blackbox.utils.WebViewDirectoryLease webViewDirectoryLease = webViewDirectoryOwner.configure(
                        new File(top.niunaijun.blackbox.core.env.BEnvironment.getSystemDir(), "webview-owners"),
                        getUserId() + ":" + packageName + ":" + processName, WebView::setDataDirectorySuffix);
                top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("webview_directory "
                        + (webViewDirectoryLease.alternate ? "alternate_owner_busy" : "primary"));
            } catch (Exception error) {
                top.niunaijun.blackbox.utils.LaunchSessionRecorder.failure("webview_directory_setup", error);
                throw new IllegalStateException("Cannot configure an exclusive WebView directory", error);
            }
        }

        top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step runtime_setup");
        VirtualRuntime.setupRuntime(processName, applicationInfo);

        top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step target_sdk");
        BRVMRuntime.get(BRVMRuntime.get().getRuntime()).setTargetSdkVersion(applicationInfo.targetSdkVersion);
        if (BuildCompat.isS()) {
            BRCompatibility.get().setTargetSdkVersion(applicationInfo.targetSdkVersion);
        }

        if (samePackageGuest) {
            Slog.i(TAG, "protocol-34 native-free guest: skipped NativeCore and native IO setup");
        } else {
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step native_core_init");
            NativeCore.init(Build.VERSION.SDK_INT);
            assert packageContext != null;
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step io_redirect");
            IOCore.get().enableRedirect(packageContext);
        }

        top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step bind_data");
        AppBindData bindData = new AppBindData();
        bindData.appInfo = applicationInfo;
        bindData.processName = processName;
        bindData.info = loadedApk;
        bindData.providers = mProviders;

        ActivityThreadAppBindDataContext activityThreadAppBindData = BRActivityThreadAppBindData.get(boundApplication);
        activityThreadAppBindData._set_instrumentationName(new ComponentName(bindData.appInfo.packageName, Instrumentation.class.getName()));
        activityThreadAppBindData._set_appInfo(bindData.appInfo);
        activityThreadAppBindData._set_info(bindData.info);
        activityThreadAppBindData._set_processName(bindData.processName);
        activityThreadAppBindData._set_providers(bindData.providers);

        mBoundApplication = bindData;

        
        if (BRNetworkSecurityConfigProvider.getRealClass() != null) {
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step network_security");
            Security.removeProvider("AndroidNSSP");
            BRNetworkSecurityConfigProvider.get().install(packageContext);
        }
        Application application;
        try {
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step before_create");
            onBeforeCreateApplication(packageName, processName, packageContext);
            
            
            try {
                top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step make_application");
                application = BRLoadedApk.get(loadedApk).makeApplication(false, null);
            } catch (Exception makeAppException) {
                Slog.e(TAG, "Failed to makeApplication, trying fallback approach", makeAppException);
                application = null;
            }
            
            
            if (application == null) {
                Slog.w(TAG, "makeApplication returned null, attempting fallback creation");
                
                
                try {
                    top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step make_application_fallback");
                    application = BRLoadedApk.get(loadedApk).makeApplication(true, null);
                } catch (Exception e) {
                    Slog.e(TAG, "Fallback makeApplication also failed", e);
                }
                
                
                if (application == null) {
                    Slog.w(TAG, "Creating minimal application context as fallback");
                    try {
                        top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step minimal_application");
                        
                        application = createMinimalApplication(packageContext, packageName);
                        if (application == null) {
                            Slog.e(TAG, "Even package context is null, this is critical");
                            throw new RuntimeException("Unable to create application context");
                        }
                    } catch (Exception contextException) {
                        Slog.e(TAG, "Failed to create fallback application context", contextException);
                        throw new RuntimeException("Unable to makeApplication - all fallback attempts failed", contextException);
                    }
                }
            }
            
            if (application == null) {
                Slog.e(TAG, "makeApplication application Error! All attempts failed");
                throw new RuntimeException("Unable to create application - all creation methods failed");
            }
            
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step fix_context");
            mInitialApplication = application;
            BRActivityThread.get(BlackBoxCore.mainThread())._set_mInitialApplication(mInitialApplication);
            ContextCompat.fix((Context) BRActivityThread.get(BlackBoxCore.mainThread()).getSystemContext());
            ContextCompat.fix(mInitialApplication);
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step providers");
            installProviders(mInitialApplication, bindData.processName, bindData.providers);

            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step before_onCreate");
            onBeforeApplicationOnCreate(packageName, processName, application);
            AppInstrumentation appInstrumentation = AppInstrumentation.get();
            appInstrumentation.injectHook();
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_onCreate_started");
            appInstrumentation.callApplicationOnCreate(application);
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_onCreate_completed");
            try {
                top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("permission INTERNET="
                        + application.checkSelfPermission("android.permission.INTERNET")
                        + " guestUid=" + android.os.Process.myUid()
                        + " hostUid=" + BlackBoxCore.getHostUid());
            } catch (Throwable ignored) { }
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_step after_onCreate");
            onAfterApplicationOnCreate(packageName, processName, application);

            HookManager.get().checkEnv(HCallbackProxy.class);
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.event("application_bind_completed");
        } catch (Exception e) {
            Slog.e(TAG, "Critical error in handleBindApplication", e);
            top.niunaijun.blackbox.utils.LaunchSessionRecorder.failure("application_bind", e);
            throw new RuntimeException("Unable to makeApplication", e);
        }
    }

    private static void ensureApacheLegacyOnSharedLibraryPath(ApplicationInfo info) {
        if (info == null) {
            return;
        }

        String jarToUse = pickApacheLegacyJarPath();
        if (jarToUse == null) {
            return;
        }

        java.util.LinkedHashSet<String> libs = new java.util.LinkedHashSet<>();
        if (info.sharedLibraryFiles != null) {
            for (String s : info.sharedLibraryFiles) {
                if (s != null && s.length() > 0) {
                    libs.add(s);
                }
            }
        }
        libs.add(jarToUse);
        info.sharedLibraryFiles = libs.toArray(new String[0]);
    }

    private static String pickApacheLegacyJarPath() {
        final String apacheLegacyJar = "/system/framework/org.apache.http.legacy.jar";
        final String apacheLegacyBootJar = "/system/framework/org.apache.http.legacy.boot.jar";

        if (top.niunaijun.blackbox.utils.BzFileUtils.isExist(apacheLegacyJar)) {
            return apacheLegacyJar;
        }
        if (top.niunaijun.blackbox.utils.BzFileUtils.isExist(apacheLegacyBootJar)) {
            return apacheLegacyBootJar;
        }
        return null;
    }

    private static void injectJarIntoClassLoader(ClassLoader target, String jarPath, Context context) {
        if (target == null || jarPath == null || jarPath.length() == 0) {
            return;
        }

        try {
            Object pathList = top.niunaijun.blackbox.utils.Reflector.on("dalvik.system.BaseDexClassLoader")
                    .field("pathList")
                    .get(target);
            if (pathList == null) {
                return;
            }

            java.util.ArrayList<java.io.File> files = new java.util.ArrayList<>();
            files.add(new java.io.File(jarPath));

            java.util.ArrayList<java.io.IOException> suppressed = new java.util.ArrayList<>();
            java.io.File optimizedDir = null;
            try {
                if (context != null) {
                    optimizedDir = context.getCodeCacheDir();
                }
            } catch (Throwable ignored) {
            }

            Object[] newElements = makeDexElements(pathList, files, optimizedDir, suppressed);
            if (newElements == null || newElements.length == 0) {
                return;
            }

            expandFieldArray(pathList, "dexElements", newElements);
        } catch (Throwable t) {
            Slog.w(TAG, "Failed to inject jar into classloader: " + t.getMessage());
        }
    }

    private static void evictHostLoadedApk(String packageName, String guestApk) {
        Object activityThread = BlackBoxCore.mainThread();
        if (activityThread == null || packageName == null) return;
        evictLoadedApkMap(activityThread, "mPackages", packageName);
        evictLoadedApkMap(activityThread, "mResourcePackages", packageName);
        evictHostApplication(activityThread, packageName, guestApk);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void evictHostApplication(Object activityThread, String packageName,
                                             String guestApk) {
        Application hostApplication = null;
        try {
            Reflector initialApplication = Reflector.with(activityThread)
                    .field("mInitialApplication");
            hostApplication = initialApplication.get();
            if (isOuterApplication(hostApplication, packageName, guestApk)) {
                initialApplication.set(null);
            } else {
                hostApplication = null;
            }
        } catch (Throwable error) {
            Slog.w(TAG, "Could not clear identity-shell mInitialApplication: "
                    + error.getMessage());
        }

        try {
            Object value = Reflector.on("android.app.LoadedApk")
                    .field("sApplications").get();
            if (value instanceof Map) {
                synchronized (value) {
                    Object cached = dereference(((Map) value).get(packageName));
                    if (cached instanceof Application &&
                            isOuterApplication((Application) cached, packageName, guestApk)) {
                        ((Map) value).remove(packageName);
                        Slog.i(TAG, "Evicted outer identity-shell Application cache");
                    }
                }
            }
        } catch (Throwable error) {
            Slog.w(TAG, "Could not evict identity-shell Application cache: "
                    + error.getMessage());
        }

        if (hostApplication == null) return;
        try {
            Object value = Reflector.with(activityThread).field("mAllApplications").get();
            if (value instanceof List) {
                ((List) value).remove(hostApplication);
                Slog.i(TAG, "Removed outer identity-shell Application from ActivityThread");
            }
        } catch (Throwable error) {
            Slog.w(TAG, "Could not remove identity-shell Application from ActivityThread: "
                    + error.getMessage());
        }
    }

    @SuppressWarnings("rawtypes")
    private static void evictLoadedApkMap(Object activityThread, String fieldName,
                                          String packageName) {
        try {
            java.lang.reflect.Field field = activityThread.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            Object value = field.get(activityThread);
            if (value instanceof Map) {
                Map map = (Map) value;
                if (map.remove(packageName) != null) {
                    Slog.i(TAG, "Evicted identity-shell LoadedApk from " + fieldName);
                }
            }
        } catch (Throwable error) {
            Slog.w(TAG, "Could not evict identity-shell " + fieldName + ": "
                    + error.getMessage());
        }
    }

    private static Object dereference(Object value) {
        return value instanceof java.lang.ref.Reference
                ? ((java.lang.ref.Reference<?>) value).get() : value;
    }

    private static boolean isOuterApplication(Application application, String packageName,
                                              String guestApk) {
        return application != null && guestApk != null &&
                packageName.equals(application.getPackageName()) &&
                !guestApk.equals(application.getApplicationInfo().sourceDir);
    }

    private static void clearStaleUnityInitState(String packageName) {
        Context context = BlackBoxCore.getContext();
        if (context == null) return;

        File marker = new File(context.getNoBackupFilesDir(), "unity-init-state-v34");
        if (marker.isFile()) return;

        boolean cleared = true;
        File[] caches = context.getFilesDir().listFiles(
                (dir, name) -> name.endsWith(".pdcache"));
        if (caches != null) {
            for (File cache : caches) {
                if (cache.exists() && !cache.delete()) {
                    cleared = false;
                    Slog.w(TAG, "Could not remove stale Unity cache " + cache.getName());
                }
            }
        }

        boolean preferencesCleared = context.getSharedPreferences(
                packageName + ".v2.playerprefs", Context.MODE_PRIVATE)
                .edit()
                .remove("APPLICATION_INIT_FAILED_TIMES")
                .remove("SkipGetDefaultExecutionOrderFailedTimes")
                .remove("PD_CACHE_INIT_FAILED_TIMES")
                .commit();
        if (!preferencesCleared) cleared = false;

        try {
            if (cleared && (marker.isFile() || marker.createNewFile())) {
                Slog.i(TAG, "Cleared stale Unity initialization state for protocol 34");
            }
        } catch (Throwable error) {
            Slog.w(TAG, "Could not mark Unity initialization migration: "
                    + error.getMessage());
        }
    }

    private static Object[] makeDexElements(Object dexPathList,
                                            java.util.ArrayList<java.io.File> files,
                                            java.io.File optimizedDirectory,
                                            java.util.ArrayList<java.io.IOException> suppressed) throws Exception {
        Class<?> cls = dexPathList.getClass();

        try {
            java.lang.reflect.Method m = cls.getDeclaredMethod(
                    "makePathElements",
                    java.util.List.class,
                    java.io.File.class,
                    java.util.List.class
            );
            m.setAccessible(true);
            Object r = m.invoke(dexPathList, files, optimizedDirectory, suppressed);
            return (Object[]) r;
        } catch (NoSuchMethodException ignored) {
        }

        java.lang.reflect.Method m = cls.getDeclaredMethod(
                "makeDexElements",
                java.util.ArrayList.class,
                java.io.File.class,
                java.util.ArrayList.class
        );
        m.setAccessible(true);
        Object r = m.invoke(dexPathList, files, optimizedDirectory, suppressed);
        return (Object[]) r;
    }

    private static void expandFieldArray(Object instance, String fieldName, Object[] extraElements)
            throws NoSuchFieldException, IllegalAccessException {
        java.lang.reflect.Field jlrField = instance.getClass().getDeclaredField(fieldName);
        jlrField.setAccessible(true);
        Object[] original = (Object[]) jlrField.get(instance);
        if (original == null) {
            jlrField.set(instance, extraElements);
            return;
        }

        Object[] combined = (Object[]) java.lang.reflect.Array.newInstance(
                original.getClass().getComponentType(),
                original.length + extraElements.length
        );
        System.arraycopy(original, 0, combined, 0, original.length);
        System.arraycopy(extraElements, 0, combined, original.length, extraElements.length);
        jlrField.set(instance, combined);
    }
    
    
    private void initializeJarEnvironment() {
        try {
            Slog.d(TAG, "Initializing JAR environment for DEX loading");
            
            
            JarManager jarManager = JarManager.getInstance();
            if (!jarManager.isReady()) {
                Slog.d(TAG, "JarManager not ready, initializing synchronously");
                jarManager.initializeSync();
            }
            
            
            File emptyJar = jarManager.getEmptyJar();
            if (emptyJar == null || !emptyJar.exists()) {
                Slog.w(TAG, "Empty JAR not available, attempting to recreate");
                jarManager.clearCache();
                jarManager.initializeSync();
                emptyJar = jarManager.getEmptyJar();
            }
            
            if (emptyJar != null && emptyJar.exists()) {
                Slog.d(TAG, "Empty JAR verified: " + emptyJar.getAbsolutePath());
            } else {
                Slog.w(TAG, "Empty JAR still not available after retry");
            }
            
        } catch (Exception e) {
            Slog.e(TAG, "Error initializing JAR environment", e);
        }
    }
    
    
    private Application createApplicationWithFallback(android.content.pm.ApplicationInfo appInfo) {
        try {
            
            Application application = createApplication(appInfo);
            if (application != null) {
                Slog.d(TAG, "Application created successfully: " + appInfo.className);
                return application;
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to create application normally: " + e.getMessage());
        }
        
        try {
            
            Slog.d(TAG, "Attempting fallback application creation");
            ClassLoader classLoader = getClassLoader(appInfo);
            if (classLoader == null) {
                Slog.w(TAG, "ClassLoader is null, using system class loader");
                classLoader = ClassLoader.getSystemClassLoader();
            }
            
            Class<?> appClass = classLoader.loadClass(appInfo.className);
            Application application = (Application) appClass.newInstance();
            
            
            ensureApplicationBaseContext(application, appInfo);
            
            Slog.d(TAG, "Fallback application creation successful");
            return application;
            
        } catch (Exception e) {
            Slog.e(TAG, "Fallback application creation failed: " + e.getMessage());
            
            
            try {
                Slog.d(TAG, "Creating minimal application wrapper");
                Application wrapper = new Application() {
                    @Override
                    public void onCreate() {
                        super.onCreate();
                        Slog.d(TAG, "Minimal application wrapper onCreate called");
                    }
                };
                
                
                ensureApplicationBaseContext(wrapper, appInfo);
                
                return wrapper;
            } catch (Exception wrapperException) {
                Slog.e(TAG, "Failed to create minimal application wrapper", wrapperException);
                return null;
            }
        }
    }
    
    
    private void installContentProvidersWithFallback(Application application, Object data) {
        try {
            List<android.content.pm.ProviderInfo> providers = getProviderInfoList(data);
            if (providers == null || providers.isEmpty()) {
                Slog.d(TAG, "No content providers to install");
                return;
            }
            
            Slog.d(TAG, "Installing " + providers.size() + " content providers");
            
            for (android.content.pm.ProviderInfo providerInfo : providers) {
                try {
                    installContentProvider(application, providerInfo);
                    Slog.d(TAG, "Successfully installed provider: " + providerInfo.name);
                } catch (Exception e) {
                    Slog.w(TAG, "Failed to install provider " + providerInfo.name + ": " + e.getMessage());
                    
                }
            }
            
        } catch (Exception e) {
            Slog.e(TAG, "Error installing content providers", e);
        }
    }
    
    
    private android.content.pm.ApplicationInfo getApplicationInfo(Object data) {
        try {
            
            if (data != null) {
                try {
                    
                    Method getInfoMethod = data.getClass().getMethod("getInfo");
                    ApplicationInfo appInfo = (ApplicationInfo) getInfoMethod.invoke(data);
                    if (appInfo != null) {
                        return appInfo;
                    }
                } catch (Exception e) {
                    Slog.w(TAG, "Error getting info from custom data object: " + e.getMessage());
                }
            }
            
            
            String packageName = BlackBoxCore.getAppPackageName();
            if (packageName != null) {
                PackageInfo packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(packageName, 0, getUserId());
                return packageInfo.applicationInfo;
            }
            
            return null;
        } catch (Exception e) {
            Slog.e(TAG, "Error getting application info", e);
            return null;
        }
    }
    
    
    private ClassLoader getClassLoader(android.content.pm.ApplicationInfo appInfo) {
        try {
            String dexPath = buildDexPath(appInfo);
            if (dexPath != null && dexPath.length() > 0) {
                return new dalvik.system.PathClassLoader(dexPath, ClassLoader.getSystemClassLoader());
            }

            return ClassLoader.getSystemClassLoader();
        } catch (Exception e) {
            Slog.w(TAG, "Error getting class loader: " + e.getMessage());
            return ClassLoader.getSystemClassLoader();
        }
    }

    private String buildDexPath(android.content.pm.ApplicationInfo appInfo) {
        if (appInfo == null) {
            return null;
        }

        java.util.LinkedHashSet<String> paths = new java.util.LinkedHashSet<>();

        if (appInfo.sourceDir != null && appInfo.sourceDir.length() > 0) {
            paths.add(appInfo.sourceDir);
        }

        if (appInfo.splitSourceDirs != null) {
            for (String split : appInfo.splitSourceDirs) {
                if (split != null && split.length() > 0) {
                    paths.add(split);
                }
            }
        }

        if (appInfo.sharedLibraryFiles != null) {
            for (String lib : appInfo.sharedLibraryFiles) {
                if (lib != null && lib.length() > 0) {
                    paths.add(lib);
                }
            }
        }

        if (paths.isEmpty()) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        for (String p : paths) {
            if (sb.length() > 0) {
                sb.append(java.io.File.pathSeparator);
            }
            sb.append(p);
        }
        return sb.toString();
    }

    
    private Application createApplication(android.content.pm.ApplicationInfo appInfo) {
        try {
            
            ClassLoader classLoader = getClassLoader(appInfo);
            Class<?> appClass = classLoader.loadClass(appInfo.className);
            Application application = (Application) appClass.newInstance();
            
            
            ensureApplicationBaseContext(application, appInfo);
            
            return application;
        } catch (Exception e) {
            Slog.e(TAG, "Error creating application: " + e.getMessage());
            return null;
        }
    }
    
    
    private void ensureApplicationBaseContext(Application application, android.content.pm.ApplicationInfo appInfo) {
        try {
            
            if (application.getBaseContext() != null) {
                Slog.d(TAG, "Application already has base context: " + appInfo.className);
                return;
            }
            
            
            Context packageContext = createPackageContext(appInfo);
            if (packageContext == null) {
                Slog.w(TAG, "Could not create package context for application: " + appInfo.className + ", using fallback");
                
                packageContext = createFallbackContext(appInfo.packageName);
            }
            
            
            if (packageContext == null) {
                Slog.e(TAG, "Failed to create any context for application: " + appInfo.className);
                return;
            }
            
            
            try {
                Method attachBaseContext = Application.class.getDeclaredMethod("attachBaseContext", Context.class);
                attachBaseContext.setAccessible(true);
                attachBaseContext.invoke(application, packageContext);
                Slog.d(TAG, "Successfully attached base context to application: " + appInfo.className);
            } catch (Exception e) {
                Slog.w(TAG, "Could not attach base context to application: " + e.getMessage());
            }
            
        } catch (Exception e) {
            Slog.e(TAG, "Error ensuring application base context: " + e.getMessage());
        }
    }
    
    
    private Context createFallbackContext(String packageName) {
        try {
            Context baseContext = BlackBoxCore.getContext();
            if (baseContext == null) {
                Slog.e(TAG, "BlackBoxCore.getContext() is null, cannot create fallback context");
                return null;
            }
            
            
            return new ContextWrapper(baseContext) {
                @Override
                public String getPackageName() {
                    return packageName;
                }
                
                @Override
                public android.content.pm.PackageManager getPackageManager() {
                    try {
                        return baseContext.getPackageManager();
                    } catch (Exception e) {
                        Slog.w(TAG, "Error getting package manager from base context: " + e.getMessage());
                        return null;
                    }
                }
                
                @Override
                public android.content.res.Resources getResources() {
                    try {
                        return baseContext.getResources();
                    } catch (Exception e) {
                        Slog.w(TAG, "Error getting resources from base context: " + e.getMessage());
                        try {
                            return android.content.res.Resources.getSystem();
                        } catch (Exception e2) {
                            Slog.e(TAG, "Error getting system resources: " + e2.getMessage());
                            return null;
                        }
                    }
                }
                
                @Override
                public ClassLoader getClassLoader() {
                    try {
                        return baseContext.getClassLoader();
                    } catch (Exception e) {
                        Slog.w(TAG, "Error getting class loader from base context: " + e.getMessage());
                        try {
                            return ClassLoader.getSystemClassLoader();
                        } catch (Exception e2) {
                            Slog.e(TAG, "Error getting system class loader: " + e2.getMessage());
                            return null;
                        }
                    }
                }
                
                @Override
                public Context getApplicationContext() {
                    try {
                        return baseContext.getApplicationContext();
                    } catch (Exception e) {
                        Slog.w(TAG, "Error getting application context from base context: " + e.getMessage());
                        return this;
                    }
                }
            };
        } catch (Exception e) {
            Slog.e(TAG, "Failed to create fallback context for " + packageName + ": " + e.getMessage());
            return null;
        }
    }
    
    
    private List<android.content.pm.ProviderInfo> getProviderInfoList(Object data) {
        try {
            
            if (data != null) {
                try {
                    
                    Method getProvidersMethod = data.getClass().getMethod("getProviders");
                    List<ProviderInfo> providers = (List<ProviderInfo>) getProvidersMethod.invoke(data);
                    if (providers != null) {
                        return providers;
                    }
                } catch (Exception e) {
                    Slog.w(TAG, "Error getting providers from custom data object: " + e.getMessage());
                }
            }
            
            
            return new ArrayList<>();
        } catch (Exception e) {
            Slog.e(TAG, "Error getting provider info list", e);
            return new ArrayList<>();
        }
    }
    
    
    private void installContentProvider(Application application, android.content.pm.ProviderInfo providerInfo) {
        try {
            
            if (application == null) {
                Slog.w(TAG, "Application is null, cannot install content provider: " + providerInfo.name);
                return;
            }
            
            
            ClassLoader classLoader = application.getClassLoader();
            if (classLoader == null) {
                Slog.w(TAG, "Application class loader is null, using system class loader for: " + providerInfo.name);
                classLoader = ClassLoader.getSystemClassLoader();
            }
            
            
            android.content.ContentProvider provider = (android.content.ContentProvider) classLoader
                .loadClass(providerInfo.name).newInstance();
            
            
            provider.attachInfo(application, providerInfo);
            
            
            
            Slog.d(TAG, "Content provider installed: " + providerInfo.name);
            
        } catch (Exception e) {
            Slog.e(TAG, "Error installing content provider " + providerInfo.name, e);
        }
    }
    
    
    private void setApplication(Application application) {
        try {
            mInitialApplication = application;
            BRActivityThread.get(BlackBoxCore.mainThread())._set_mInitialApplication(application);
            Slog.d(TAG, "Application set in ActivityThread successfully");
        } catch (Exception e) {
            Slog.e(TAG, "Error setting application in ActivityThread", e);
        }
    }

    private void handleSecurityException(SecurityException se, String packageName, String processName, Context packageContext) {
        Slog.w(TAG, "Handling SecurityException for " + packageName);
        
        
        try {
                            Application basicApp = createMinimalApplication(packageContext, packageName);
            if (basicApp != null) {
                mInitialApplication = basicApp;
                BRActivityThread.get(BlackBoxCore.mainThread())._set_mInitialApplication(mInitialApplication);
                ContextCompat.fix(mInitialApplication);
                
                
                Slog.w(TAG, "Created basic application, skipping problematic operations");
                return;
            }
        } catch (Exception e) {
            Slog.e(TAG, "Failed to create basic application after SecurityException: " + e.getMessage());
        }
        
        
        throw new RuntimeException("Unable to handle SecurityException", se);
    }

    private void installProvidersWithErrorHandling(Context context, String processName, List<ProviderInfo> providers) {
        long origId = Binder.clearCallingIdentity();
        try {
            for (ProviderInfo providerInfo : providers) {
                try {
                    if (processName.equals(providerInfo.processName) ||
                            providerInfo.processName.equals(context.getPackageName()) || providerInfo.multiprocess) {
                        installProvider(BlackBoxCore.mainThread(), context, providerInfo, null);
                    }
                } catch (SecurityException se) {
                    Slog.w(TAG, "SecurityException installing provider " + providerInfo.name + ": " + se.getMessage());
                    
                } catch (Throwable t) {
                    Slog.w(TAG, "Error installing provider " + providerInfo.name + ": " + t.getMessage());
                    
                }
            }
        } finally {
            Binder.restoreCallingIdentity(origId);
            try {
                ContentProviderDelegate.init(context);
            } catch (Exception e) {
                Slog.w(TAG, "Error initializing ContentProviderDelegate: " + e.getMessage());
            }
        }
    }

    public static Context createPackageContext(ApplicationInfo info) {
        boolean exactPackageGuest = info.packageName.equals(BlackBoxCore.getHostPkg());
        if (!exactPackageGuest) {
            try {
                return BlackBoxCore.getContext().createPackageContext(info.packageName,
                        Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            } catch (Exception e) {
                Slog.w(TAG, "Framework package context failed for " + info.packageName + ": " + e);
            }
        } else {
            Slog.i(TAG, "Creating exact-package guest context from virtual ApplicationInfo");
        }
        try {
            Object activityThread = BlackBoxCore.mainThread();
            Class<?> compatibilityInfoClass = Class.forName(
                    "android.content.res.CompatibilityInfo");
            Object compatibilityInfo;
            try {
                compatibilityInfo = Reflector.on(compatibilityInfoClass)
                        .field("DEFAULT_COMPATIBILITY_INFO").get();
            } catch (Throwable defaultError) {
                Object appBindData = Reflector.with(activityThread)
                        .field("mBoundApplication").get();
                compatibilityInfo = Reflector.with(appBindData)
                        .field("compatInfo").get();
                Slog.i(TAG, "Using bound process CompatibilityInfo for guest context");
            }
            Object loadedApk = Reflector.with(activityThread).method(
                    "getPackageInfo",
                    ApplicationInfo.class,
                    compatibilityInfoClass,
                    int.class).call(
                    info,
                    compatibilityInfo,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            if (loadedApk == null) {
                throw new IllegalStateException("ActivityThread returned a null LoadedApk");
            }
            Context context;
            if (exactPackageGuest) {
                BRLoadedApk.getWithException(loadedApk)._set_mSecurityViolation(false);
                BRLoadedApk.getWithException(loadedApk)._set_mApplicationInfo(info);
                Reflector.with(loadedApk).field("mClassLoader").set(null);
                Object instrumentedAppDir = Reflector.with(activityThread)
                        .field("mInstrumentedAppDir").get();
                Object instrumentationAppDir = Reflector.with(activityThread)
                        .field("mInstrumentationAppDir").get();
                if (TextUtils.isEmpty(info.sourceDir)) {
                    throw new IllegalStateException("Guest ApplicationInfo has no sourceDir");
                }
                Application application;
                try {
                    Reflector.with(activityThread).field("mInstrumentedAppDir").set("");
                    Reflector.with(activityThread).field("mInstrumentationAppDir").set("");
                    // The shell Application has already installed its network policy in this
                    // process. Replace it before Android creates the exact-package guest, or a
                    // guest with per-domain rules fails before its first Activity can draw.
                    if (BRNetworkSecurityConfigProvider.getRealClass() != null) {
                        Security.removeProvider("AndroidNSSP");
                        Context guestContext = (Context) Reflector.on(Class.forName(
                                "android.app.ContextImpl")).method(
                                "createAppContext",
                                Class.forName("android.app.ActivityThread"),
                                Class.forName("android.app.LoadedApk"))
                                .call(activityThread, loadedApk);
                        BRNetworkSecurityConfigProvider.get().install(guestContext);
                        Slog.i(TAG, "Installed guest network policy before exact-package Application");
                    }
                    application = BRLoadedApk.getWithException(loadedApk)
                            .makeApplication(false, null);
                } finally {
                    Reflector.with(activityThread).field("mInstrumentedAppDir")
                            .set(instrumentedAppDir);
                    Reflector.with(activityThread).field("mInstrumentationAppDir")
                            .set(instrumentationAppDir);
                }
                context = application == null ? null : application.getBaseContext();
                Slog.i(TAG, "Created guest Application context through LoadedApk without instrumentation paths");
            } else {
                context = Reflector.on(Class.forName("android.app.ContextImpl")).method(
                        "createAppContext",
                        Class.forName("android.app.ActivityThread"),
                        Class.forName("android.app.LoadedApk")).call(activityThread, loadedApk);
            }
            if (context != null) {
                Slog.i(TAG, "Created guest context directly from virtual ApplicationInfo for "
                        + info.packageName);
                return context;
            }
        } catch (Throwable error) {
            Slog.e(TAG, "Direct guest context creation failed for " + info.packageName, error);
            if (exactPackageGuest) {
                throw new IllegalStateException("Unable to create exact-package guest context",
                        error);
            }
        }
        return null;
    }

    
    private static Context createMinimalPackageContext(ApplicationInfo info) {
        try {
            
            Context baseContext = BlackBoxCore.getContext();
            
            
            try {
                Context packageContext = baseContext.createPackageContext(info.packageName, 0);
                if (packageContext != null) {
                    Slog.d(TAG, "Successfully created package context with minimal flags for " + info.packageName);
                    return packageContext;
                }
            } catch (Exception e) {
                Slog.w(TAG, "Failed to create package context with minimal flags for " + info.packageName + ": " + e.getMessage());
            }
            
            
            try {
                Context packageContext = baseContext.createPackageContext(info.packageName, Context.CONTEXT_IGNORE_SECURITY);
                if (packageContext != null) {
                    Slog.d(TAG, "Successfully created package context with ignore security for " + info.packageName);
                    return packageContext;
                }
            } catch (Exception e) {
                Slog.w(TAG, "Failed to create package context with ignore security for " + info.packageName + ": " + e.getMessage());
            }
            
            
            try {
                Context packageContext = baseContext.createPackageContext(info.packageName, Context.CONTEXT_INCLUDE_CODE);
                if (packageContext != null) {
                    Slog.d(TAG, "Successfully created package context with include code for " + info.packageName);
                    return packageContext;
                }
            } catch (Exception e) {
                Slog.w(TAG, "Failed to create package context with include code for " + info.packageName + ": " + e.getMessage());
            }
            
        } catch (Exception e) {
            Slog.e(TAG, "Failed to create minimal package context for " + info.packageName + ": " + e.getMessage());
        }
        
        
        Slog.w(TAG, "Using base context as fallback for " + info.packageName);
        return createWrappedBaseContext(info.packageName);
    }

    
    private static Context createWrappedBaseContext(String packageName) {
        try {
            Context baseContext = BlackBoxCore.getContext();
            
            
            return new ContextWrapper(baseContext) {
                @Override
                public String getPackageName() {
                    return packageName;
                }
                
                @Override
                public PackageManager getPackageManager() {
                    return baseContext.getPackageManager();
                }
                
                @Override
                public Resources getResources() {
                    return baseContext.getResources();
                }
                
                @Override
                public ClassLoader getClassLoader() {
                    return baseContext.getClassLoader();
                }
                
                @Override
                public Context getApplicationContext() {
                    return baseContext.getApplicationContext();
                }
            };
        } catch (Exception e) {
            Slog.e(TAG, "Failed to create wrapped base context for " + packageName + ": " + e.getMessage());
            
            return BlackBoxCore.getContext();
        }
    }

    private void installProviders(Context context, String processName, List<ProviderInfo> provider) {
        long origId = Binder.clearCallingIdentity();
        try {
            for (ProviderInfo providerInfo : provider) {
                try {
                    if (processName.equals(providerInfo.processName) ||
                            providerInfo.processName.equals(context.getPackageName()) || providerInfo.multiprocess) {
                        installProvider(BlackBoxCore.mainThread(), context, providerInfo, null);
                    }
                } catch (Throwable ignored) {
                }
            }
        } finally {
            Binder.restoreCallingIdentity(origId);
            ContentProviderDelegate.init(context);
        }
    }

    public Object getPackageInfo() {
        return mBoundApplication.info;
    }

    public static void installProvider(Object mainThread, Context context, ProviderInfo providerInfo, Object holder) throws Throwable {
        Method installProvider = Reflector.findMethodByFirstName(mainThread.getClass(), "installProvider");
        if (installProvider != null) {
            installProvider.setAccessible(true);
            installProvider.invoke(mainThread, context, holder, providerInfo, false, true, true);
        }
    }



    @Override
    public IBinder getActivityThread() {
        return BRActivityThread.get(BlackBoxCore.mainThread()).getApplicationThread();
    }

    @Override
    public void bindApplication() {
        if (!isInit()) {
            bindApplication(getAppPackageName(), getAppProcessName());
        }
    }

    @Override
    public void stopService(Intent intent) {
        AppServiceDispatcher.get().stopService(intent);
    }

    @Override
    public void restartJobService(String selfId) throws RemoteException {

    }

    @Override
    public IBinder acquireContentProviderClient(ProviderInfo providerInfo) throws RemoteException {
        if (!isInit()) {
            bindApplication(BActivityThread.getAppConfig().packageName, BActivityThread.getAppConfig().processName);
        }
        String[] split = providerInfo.authority.split(";");
        for (String auth : split) {
            ContentProviderClient contentProviderClient = BlackBoxCore.getContext()
                    .getContentResolver().acquireContentProviderClient(auth);
            IInterface iInterface = BRContentProviderClient.get(contentProviderClient).mContentProvider();
            if (iInterface == null)
                continue;
            return iInterface.asBinder();
        }
        return null;
    }

    @Override
    public IBinder peekService(Intent intent) {
        return AppServiceDispatcher.get().peekService(intent);
    }

    @Override
    public void finishActivity(final IBinder token) {
        mH.post(() -> {
            Map<IBinder, Object> activities = BRActivityThread.get(BlackBoxCore.mainThread()).mActivities();
            if (activities.isEmpty())
                return;
            Object clientRecord = activities.get(token);
            if (clientRecord == null)
                return;
            Activity activity = getActivityByToken(token);

            while (activity.getParent() != null) {
                activity = activity.getParent();
            }

            int resultCode = BRActivity.get(activity).mResultCode();
            Intent resultData = BRActivity.get(activity).mResultData();
            ActivityManagerCompat.finishActivity(token, resultCode, resultData);
            BRActivity.get(activity)._set_mFinished(true);
        });
    }

    @Override
    public void handleNewIntent(final IBinder token, final Intent intent) {
        mH.post(() -> performNewIntent(token, intent));
    }

    @Override
    public int handleNewIntentForActivity(ComponentName componentName, Intent intent) {
        if (componentName == null || intent == null) {
            return -1;
        }

        Map<IBinder, Object> activities =
                BRActivityThread.get(BlackBoxCore.mainThread()).mActivities();
        for (Map.Entry<IBinder, Object> entry : activities.entrySet()) {
            Object clientRecord = entry.getValue();
            if (clientRecord == null) {
                continue;
            }

            Activity activity = BRActivityThreadActivityClientRecord.get(clientRecord).activity();
            if (activity == null
                    || !componentName.getClassName().equals(activity.getClass().getName())
                    || activity.isFinishing()) {
                continue;
            }

            int taskId = activity.getTaskId();
            // Do not wait for onNewIntent here. This method is called by BlackBox's activity
            // manager server, while Facebook's onNewIntent immediately calls finish(), which
            // enters that server again. Waiting would deadlock both sides. Queue the callback
            // before the server moves the virtual task to the front, then return its task ID.
            //
            // Also keep the callback as a plain Intent. ReferrerIntent appends private parcel
            // data; Facebook returns the callback intent as its activity result, and Android's
            // finishActivity endpoint rejects those trailing bytes.
            Intent callback = new Intent(intent);
            mH.post(() -> {
                if (activity.isFinishing()) {
                    return;
                }
                try {
                    Instrumentation instrumentation =
                            BRActivityThread.get(BlackBoxCore.mainThread()).mInstrumentation();
                    if (instrumentation == null) {
                        Log.w(TAG, "No instrumentation available for live activity delivery");
                        return;
                    }
                    instrumentation.callActivityOnNewIntent(activity, callback);
                    Log.i(TAG, "Delivered a new intent to the running guest activity");
                } catch (Throwable error) {
                    Log.w(TAG, "Could not deliver a new intent to the running guest activity", error);
                }
            });
            Log.i(TAG, "Queued a new intent for the running guest activity");
            return taskId;
        }
        Log.w(TAG, "No live guest activity matched " + componentName.getClassName());
        return -1;
    }

    private boolean performNewIntent(IBinder token, Intent intent) {
        Intent newIntent = makeReferrerIntent(intent);
        Object mainThread = BlackBoxCore.mainThread();
        if (BRActivityThread.get(mainThread)._check_performNewIntents(null, null) != null) {
            BRActivityThread.get(mainThread).performNewIntents(
                    token,
                    Collections.singletonList(newIntent)
            );
            return true;
        }
        if (BRActivityThreadNMR1.get(mainThread)
                ._check_performNewIntents(null, null, false) != null) {
            BRActivityThreadNMR1.get(mainThread).performNewIntents(
                    token,
                    Collections.singletonList(newIntent),
                    true);
            return true;
        }
        if (BRActivityThreadQ.get(mainThread)._check_handleNewIntent(null, null) != null) {
            BRActivityThreadQ.get(mainThread)
                    .handleNewIntent(token, Collections.singletonList(newIntent));
            return true;
        }
        return false;
    }

    private Intent makeReferrerIntent(Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            return BRReferrerIntent.get()._new(intent, BlackBoxCore.getHostPkg());
        }
        return intent;
    }

    @Override
    public void scheduleReceiver(ReceiverData data) throws RemoteException {
        if (!isInit()) {
            bindApplication();
        }
        mH.post(() -> {
            BroadcastReceiver mReceiver = null;
            Intent intent = data.intent;
            ActivityInfo activityInfo = data.activityInfo;
            BroadcastReceiver.PendingResult pendingResult = data.data.build();

            try {
                Context baseContext = mInitialApplication.getBaseContext();
                ClassLoader classLoader = baseContext.getClassLoader();
                intent.setExtrasClassLoader(classLoader);

                mReceiver = (BroadcastReceiver) classLoader.loadClass(activityInfo.name).newInstance();
                BRBroadcastReceiver.get(mReceiver).setPendingResult(pendingResult);
                mReceiver.onReceive(baseContext, intent);
                BroadcastReceiver.PendingResult finish = BRBroadcastReceiver.get(mReceiver).getPendingResult();
                if (finish != null) {
                    finish.finish();
                }
                BlackBoxCore.getBActivityManager().finishBroadcast(data.data);
            } catch (Throwable throwable) {
                throwable.printStackTrace();
                Slog.e(TAG,
                        "Error receiving broadcast " + intent
                                + " in " + mReceiver);
            }
        });
    }

    public static Activity getActivityByToken(IBinder token) {
        Map<IBinder, Object> iBinderObjectMap =
                BRActivityThread.get(BlackBoxCore.mainThread()).mActivities();
        return BRActivityThreadActivityClientRecord.get(iBinderObjectMap.get(token)).activity();
    }

    private void onBeforeCreateApplication(String packageName, String processName, Context context) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.beforeCreateApplication(packageName, processName, context, BActivityThread.getUserId());
        }
    }

    private void onBeforeApplicationOnCreate(String packageName, String processName, Application application) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.beforeApplicationOnCreate(packageName, processName, application, BActivityThread.getUserId());
        }
    }

    private void onAfterApplicationOnCreate(String packageName, String processName, Application application) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.afterApplicationOnCreate(packageName, processName, application, BActivityThread.getUserId());
        }
    }

    
    public static void ensureActivityContext(Activity activity) {
        if (activity == null) {
            return;
        }
        
        try {
            
            Context currentContext = activity.getBaseContext();
            if (currentContext != null) {
                Slog.d(TAG, "Activity already has context: " + activity.getClass().getName());
                return;
            }
            
            Slog.w(TAG, "Activity has null context, ensuring valid context: " + activity.getClass().getName());
            
            
            Context validContext = null;
            try {
                validContext = getApplication();
                if (validContext == null) {
                    validContext = BlackBoxCore.getContext();
                }
            } catch (Exception e) {
                Slog.w(TAG, "Could not get application context: " + e.getMessage());
                validContext = BlackBoxCore.getContext();
            }
            
            if (validContext != null) {
                
                try {
                    Context packageContext = validContext.createPackageContext(
                        activity.getPackageName(),
                        Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
                    );
                    
                    
                    java.lang.reflect.Method attachBaseContext = Activity.class.getDeclaredMethod("attachBaseContext", Context.class);
                    attachBaseContext.setAccessible(true);
                    attachBaseContext.invoke(activity, packageContext);
                    Slog.d(TAG, "Successfully attached package context to activity: " + activity.getClass().getName());
                } catch (Exception e) {
                    Slog.w(TAG, "Could not attach base context to activity: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            Slog.e(TAG, "Error ensuring activity context: " + e.getMessage());
        }
    }

    
    public static void hookActivityThread() {
        try {
            
            Object activityThread = BlackBoxCore.mainThread();
            if (activityThread != null) {
                
                Instrumentation instrumentation = BRActivityThread.get(activityThread).mInstrumentation();
                if (instrumentation != null) {
                    Slog.d(TAG, "Found ActivityThread instrumentation, ensuring it's our AppInstrumentation");
                    
                    
                    if (!(instrumentation instanceof AppInstrumentation)) {
                        Slog.w(TAG, "ActivityThread instrumentation is not our AppInstrumentation, attempting to replace");
                        
                        
                        try {
                            AppInstrumentation appInstrumentation = AppInstrumentation.get();
                            appInstrumentation.injectHook();
                            Slog.d(TAG, "Successfully replaced ActivityThread instrumentation with AppInstrumentation");
                        } catch (Exception e) {
                            Slog.w(TAG, "Could not replace ActivityThread instrumentation: " + e.getMessage());
                        }
                    } else {
                        Slog.d(TAG, "ActivityThread instrumentation is already our AppInstrumentation");
                    }
                } else {
                    Slog.w(TAG, "ActivityThread instrumentation is null");
                }
            } else {
                Slog.w(TAG, "ActivityThread is null");
            }
        } catch (Exception e) {
            Slog.e(TAG, "Error hooking ActivityThread: " + e.getMessage());
        }
    }

    
    private Application createMinimalApplication(Context packageContext, String packageName) {
        try {
            Slog.d(TAG, "Creating minimal application for " + packageName);
            if (packageContext == null) return null;
            Application app = Instrumentation.newApplication(Application.class, packageContext);
            Slog.d(TAG, "Minimal application created successfully for " + packageName);
            return app;
        } catch (Exception e) {
            Slog.e(TAG, "Error creating minimal application for " + packageName, e);
            return null;
        }
    }

    public static class AppBindData {
        String processName;
        ApplicationInfo appInfo;
        List<ProviderInfo> providers;
        Object info;
    }
}
