package top.niunaijun.blackbox.utils;

import android.os.DeadObjectException;
import android.os.RemoteException;
import android.os.TransactionTooLargeException;
import org.junit.Test;
import static org.junit.Assert.*;

public class InstallServiceFailureTest {
    @Test public void lookupAndBinderFailuresRetainFixedOperationAndCause() {
        assertEquals("install_service:lookup:unavailable", InstallFailureDiagnostics.serviceFailure(null));
        assertEquals("install_service:transact:binder_died", InstallFailureDiagnostics.serviceFailure(new DeadObjectException()));
        assertEquals("install_service:transact:transaction_too_large", InstallFailureDiagnostics.serviceFailure(new TransactionTooLargeException()));
        assertEquals("install_service:transact:remote_exception", InstallFailureDiagnostics.serviceFailure(new RemoteException("private-account")));
        for (Throwable error : new Throwable[]{null, new DeadObjectException(), new TransactionTooLargeException(), new RemoteException()}) {
            String code = InstallFailureDiagnostics.serviceFailure(error);
            assertEquals(code, InstallFailureDiagnostics.resultCategory(code));
        }
        assertEquals("unclassified", InstallFailureDiagnostics.resultCategory("install_service:transact:private-account"));
        assertEquals("service_unavailable", InstallFailureDiagnostics.resultCategory("Remote exception during install"));
    }
}
