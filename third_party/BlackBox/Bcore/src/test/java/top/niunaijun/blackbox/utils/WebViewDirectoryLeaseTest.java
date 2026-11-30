package top.niunaijun.blackbox.utils;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class WebViewDirectoryLeaseTest {
    @Test public void bindRetriesRetainOneProfileAndNeverReconfigureChromium() throws Exception {
        File root = Files.createTempDirectory("webview-rebind-").toFile();
        String primary = "0:a.game:a.game";
        int[] configurations = {0};
        try (WebViewDirectoryLease.ProcessOwner owner = new WebViewDirectoryLease.ProcessOwner()) {
            WebViewDirectoryLease first = owner.configure(root, primary, suffix -> configurations[0]++);
            // A later NativeCore/Application failure can retry binding before isInit becomes true.
            for (int retry = 0; retry < 12; retry++) {
                assertSame(first, owner.configure(root, primary, suffix -> { throw new AssertionError("suffix reset"); }));
            }
            assertEquals(1, configurations[0]);
            assertEquals(1, root.list().length);
            assertEquals(WebViewDirectoryLease.FailureReason.INVALID_IDENTITY,
                    assertThrows(WebViewDirectoryLease.LeaseException.class,
                            () -> owner.configure(root, "0:other.game:other.game", suffix -> {})).reason);
            try (WebViewDirectoryLease anotherProcess = WebViewDirectoryLease.acquire(root, primary)) {
                assertTrue(anotherProcess.alternate); // The original lease was not released on a retry.
            }
        } finally {
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }

    @Test public void failedSuffixConfigurationReleasesOnlyTheUncommittedLease() throws Exception {
        File root = Files.createTempDirectory("webview-config-failure-").toFile();
        try (WebViewDirectoryLease.ProcessOwner owner = new WebViewDirectoryLease.ProcessOwner()) {
            assertThrows(IllegalStateException.class,
                    () -> owner.configure(root, "0:a.game:a.game", suffix -> { throw new IllegalStateException(); }));
            WebViewDirectoryLease retry = owner.configure(root, "0:a.game:a.game", suffix -> {});
            assertFalse(retry.alternate);
        } finally {
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }

    @Test public void ownershipIsExclusiveAcrossRealOperatingSystemProcesses() throws Exception {
        File root = Files.createTempDirectory("webview-process-").toFile();
        String primary = "0:a.game:a.game";
        File javaExecutable = new File(System.getProperty("java.home"), "bin/java.exe");
        if (!javaExecutable.isFile()) javaExecutable = new File(System.getProperty("java.home"), "bin/java");
        String classpath = new File(WebViewDirectoryLease.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                + File.pathSeparator + new File(OwnerProcess.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process child = new ProcessBuilder(javaExecutable.getAbsolutePath(), "-cp", classpath,
                OwnerProcess.class.getName(), root.getAbsolutePath(), primary).redirectErrorStream(true).start();
        try {
            assertEquals("ready", new java.io.BufferedReader(new java.io.InputStreamReader(
                    child.getInputStream(), java.nio.charset.StandardCharsets.UTF_8)).readLine());
            try (WebViewDirectoryLease overlap = WebViewDirectoryLease.acquire(root, primary)) {
                assertTrue(overlap.alternate);
                assertNotEquals(primary, overlap.suffix);
            }
            child.getOutputStream().close();
            assertTrue(child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0, child.exitValue());
            try (WebViewDirectoryLease nextLaunch = WebViewDirectoryLease.acquire(root, primary)) {
                assertEquals(primary, nextLaunch.suffix);
            }
        } finally {
            child.destroyForcibly();
            child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }

    public static class OwnerProcess {
        public static void main(String[] args) throws Exception {
            try (WebViewDirectoryLease lease = WebViewDirectoryLease.acquire(new File(args[0]), args[1])) {
                System.out.println("ready");
                System.out.flush();
                System.in.read();
            }
        }
    }

    @Test public void overlappingOwnersUseBoundedAlternatesAndReuseOriginalAfterExit() throws Exception {
        File root = Files.createTempDirectory("webview-owners-").toFile();
        List<WebViewDirectoryLease> leases = new ArrayList<>();
        String primary = "0:com.king.candycrushsaga:com.king.candycrushsaga";
        try {
            for (int i = 0; i < 4; i++) {
                WebViewDirectoryLease lease = WebViewDirectoryLease.acquire(root, primary);
                assertEquals(i == 0 ? primary : "bb-alternate-" + i + ":" + primary, lease.suffix);
                assertEquals(i != 0, lease.alternate);
                leases.add(lease);
            }
            assertEquals(WebViewDirectoryLease.FailureReason.ALL_OWNERS_BUSY,
                    assertThrows(WebViewDirectoryLease.LeaseException.class,
                            () -> WebViewDirectoryLease.acquire(root, primary)).reason);
            assertEquals(4, root.list().length); // No PID/time-dependent unbounded profile creation.
            leases.remove(0).close();
            try (WebViewDirectoryLease reused = WebViewDirectoryLease.acquire(root, primary)) {
                assertEquals(primary, reused.suffix);
                assertFalse(reused.alternate);
            }
        } finally {
            for (WebViewDirectoryLease lease : leases) lease.close();
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }

    @Test public void gamesUsersAndProcessesDoNotShareOwnership() throws Exception {
        File root = Files.createTempDirectory("webview-identities-").toFile();
        List<WebViewDirectoryLease> leases = new ArrayList<>();
        try {
            for (String suffix : new String[]{"0:a.game:a.game", "1:a.game:a.game",
                    "0:a.game:a.game:worker", "0:b.game:b.game"}) {
                WebViewDirectoryLease lease = WebViewDirectoryLease.acquire(root, suffix);
                leases.add(lease);
                assertEquals(suffix, lease.suffix);
                assertFalse(lease.alternate);
            }
            assertThrows(java.io.IOException.class, () -> WebViewDirectoryLease.acquire(root, "../escape"));
            assertThrows(java.io.IOException.class, () -> WebViewDirectoryLease.acquire(root, ""));
        } finally {
            for (WebViewDirectoryLease lease : leases) lease.close();
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }

    @Test public void diagnosticCodesDistinguishInvalidIdentityDirectoryAndFileFailures() throws Exception {
        File root = Files.createTempDirectory("webview-failures-").toFile();
        File blocked = new File(root, "private-account-path");
        try {
            assertEquals(WebViewDirectoryLease.FailureReason.INVALID_IDENTITY,
                    assertThrows(WebViewDirectoryLease.LeaseException.class,
                            () -> WebViewDirectoryLease.acquire(root, "../escape")).reason);
            assertTrue(blocked.createNewFile());
            assertEquals(WebViewDirectoryLease.FailureReason.OWNERSHIP_DIRECTORY_UNAVAILABLE,
                    assertThrows(WebViewDirectoryLease.LeaseException.class,
                            () -> WebViewDirectoryLease.acquire(blocked, "0:a.game:a.game")).reason);
            assertTrue(blocked.delete());
            // Occupy the first ownership-file path with a directory, not a lock owner.
            try (WebViewDirectoryLease lease = WebViewDirectoryLease.acquire(root, "0:a.game:a.game")) { }
            File slot = root.listFiles()[0];
            assertTrue(slot.delete());
            assertTrue(slot.mkdir());
            WebViewDirectoryLease.LeaseException failure = assertThrows(WebViewDirectoryLease.LeaseException.class,
                    () -> WebViewDirectoryLease.acquire(root, "0:a.game:a.game"));
            assertEquals(WebViewDirectoryLease.FailureReason.OWNERSHIP_FILE_OPEN_FAILED, failure.reason);
            String report = LaunchSessionRecorder.exceptionFrames(new IllegalStateException("private-token", failure));
            assertTrue(report.contains("webview_directory_failure: ownership_file_open_failed"));
            assertFalse(report.contains(root.getAbsolutePath()));
            assertFalse(report.contains(slot.getName()));
            assertFalse(report.contains("private-token"));
            assertEquals(1, root.list().length); // Fail closed: don't silently choose a new profile.
        } finally {
            for (File file : root.listFiles()) assertTrue(file.delete());
            assertTrue(root.delete());
        }
    }
}
