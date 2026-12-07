package com.cscommander.net;

import net.schmizz.sshj.SSHClient;
import net.schmizz.sshj.sftp.RemoteResourceInfo;
import net.schmizz.sshj.sftp.SFTPClient;
import net.schmizz.sshj.transport.verification.OpenSSHKnownHosts;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPSClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Small protocol-neutral remote file service for FTP, explicit FTPS and SFTP.
 * Credentials are supplied for each connection and are never persisted here.
 */
public final class RemoteConnectionService implements AutoCloseable {
    public enum Protocol { FTP, FTPS, SFTP }

    public record ConnectionSettings(
            Protocol protocol, String host, int port, String username,
            String password, String initialDirectory) {
        public ConnectionSettings {
            Objects.requireNonNull(protocol, "protocol");
            if (host == null || host.isBlank()) throw new IllegalArgumentException("Server address is required.");
            if (port < 1 || port > 65535) throw new IllegalArgumentException("Port must be between 1 and 65535.");
            if (username == null || username.isBlank()) throw new IllegalArgumentException("Username is required.");
            password = password == null ? "" : password;
            initialDirectory = initialDirectory == null || initialDirectory.isBlank() ? "/" : initialDirectory;
        }
    }

    public record RemoteEntry(String name, String path, boolean directory, long size, long modifiedMillis) {}

    private final Protocol protocol;
    private volatile FTPClient ftp;
    private volatile SSHClient ssh;
    private volatile SFTPClient sftp;
    private volatile java.io.InputStream activeDownloadStream;
    private String currentDirectory = "/";

    public RemoteConnectionService(ConnectionSettings settings) throws IOException {
        protocol = settings.protocol();
        switch (protocol) {
            case FTP -> connectFtp(settings, false);
            case FTPS -> connectFtp(settings, true);
            case SFTP -> connectSftp(settings);
        }
        changeDirectory(settings.initialDirectory());
    }

    private void connectFtp(ConnectionSettings settings, boolean secure) throws IOException {
        if (secure) {
            FTPSClient client = new FTPSClient("TLS", false);
            client.setEndpointCheckingEnabled(true);
            client.setConnectTimeout(15_000);
            client.setDefaultTimeout(15_000);
            ftp = client;
        } else {
            ftp = new FTPClient();
            ftp.setConnectTimeout(15_000);
            ftp.setDefaultTimeout(15_000);
        }
        ftp.setControlEncoding("UTF-8");
        ftp.connect(settings.host(), settings.port());
        if (!ftp.login(settings.username(), settings.password())) {
            String reply = ftp.getReplyString();
            close();
            throw new IOException("Login failed: " + reply);
        }
        ftp.enterLocalPassiveMode();
        ftp.setFileType(FTP.BINARY_FILE_TYPE);
        if (secure) {
            FTPSClient tls = (FTPSClient) ftp;
            tls.execPBSZ(0);
            tls.execPROT("P");
        }
        if (!FTPReplyUtil.isPositiveCompletion(ftp.getReplyCode())) {
            String reply = ftp.getReplyString();
            close();
            throw new IOException("Server rejected connection: " + reply);
        }
    }

    private void connectSftp(ConnectionSettings settings) throws IOException {
        ssh = new SSHClient();
        ssh.setConnectTimeout(15_000);
        ssh.setTimeout(15_000);
        // Only accept host keys present in the user's OpenSSH known_hosts file.
        ssh.loadKnownHosts();
        ssh.connect(settings.host(), settings.port());
        ssh.authPassword(settings.username(), settings.password());
        sftp = ssh.newSFTPClient();
    }

    public synchronized List<RemoteEntry> list(String directory) throws IOException {
        ensureConnected();
        changeDirectory(directory);
        List<RemoteEntry> result = new ArrayList<>();
        if (protocol == Protocol.SFTP) {
            for (RemoteResourceInfo item : sftp.ls(currentDirectory)) {
                String name = item.getName();
                if (".".equals(name) || "..".equals(name)) continue;
                String path = join(currentDirectory, name);
                boolean dir = item.isDirectory();
                long size = dir ? 0L : item.getAttributes().getSize();
                long modified = item.getAttributes().getMtime() * 1000L;
                result.add(new RemoteEntry(name, path, dir, size, modified));
            }
        } else {
            for (FTPFile item : ftp.listFiles(currentDirectory)) {
                String name = item.getName();
                if (".".equals(name) || "..".equals(name)) continue;
                result.add(new RemoteEntry(name, join(currentDirectory, name),
                        item.isDirectory(), item.isDirectory() ? 0L : item.getSize(),
                        item.getTimestamp() == null ? 0L : item.getTimestamp().getTimeInMillis()));
            }
        }
        result.sort((a, b) -> {
            if (a.directory() != b.directory()) return a.directory() ? -1 : 1;
            return a.name().compareToIgnoreCase(b.name());
        });
        return result;
    }

    public synchronized void changeDirectory(String path) throws IOException {
        ensureConnected();
        String requested = path == null || path.isBlank() ? "/" : path;
        boolean ok = protocol == Protocol.SFTP
                ? sftp.canonicalize(requested) != null
                : ftp.changeWorkingDirectory(requested);
        if (!ok) throw new IOException("Remote directory not available: " + requested);
        currentDirectory = protocol == Protocol.SFTP ? sftp.canonicalize(requested) : ftp.printWorkingDirectory();
    }

    public synchronized String currentDirectory() { return currentDirectory; }

    public synchronized void download(String remotePath, Path localFile) throws IOException {
        download(remotePath, localFile, ignored -> { });
    }

    /** Downloads a file and reports bytes written so the UI can show live progress. */
    public synchronized void download(String remotePath, Path localFile,
                                      java.util.function.LongConsumer progress) throws IOException {
        ensureConnected();
        Path target = localFile.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent != null) Files.createDirectories(parent);
        if (protocol == Protocol.SFTP) {
            sftp.getFileTransfer().download(remotePath, target.toString());
            progress.accept(Files.size(target));
        } else {
            long transferred = 0L;
            try (var output = Files.newOutputStream(target);
                 var input = ftp.retrieveFileStream(remotePath)) {
                if (input == null) throw new IOException("Download failed: " + ftp.getReplyString());
                activeDownloadStream = input;
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Download cancelled.");
                    output.write(buffer, 0, count);
                    transferred += count;
                    progress.accept(transferred);
                }
            } catch (IOException ex) {
                Files.deleteIfExists(target);
                throw ex;
            } finally {
                activeDownloadStream = null;
            }
            if (!ftp.completePendingCommand()) {
                Files.deleteIfExists(target);
                throw new IOException("Download failed: " + ftp.getReplyString());
            }
        }
    }

    public synchronized void upload(Path localFile, String remotePath) throws IOException {
        ensureConnected();
        if (!Files.isRegularFile(localFile)) throw new IOException("Select a local file.");
        if (protocol == Protocol.SFTP) {
            sftp.getFileTransfer().upload(localFile.toString(), remotePath);
        } else {
            try (var input = Files.newInputStream(localFile)) {
                if (!ftp.storeFile(remotePath, input)) throw new IOException("Upload failed: " + ftp.getReplyString());
            }
        }
    }

    public synchronized void createDirectory(String name) throws IOException {
        createDirectory(currentDirectory, name);
    }

    public synchronized void createDirectory(String parent, String name) throws IOException {
        ensureConnected();
        String path = join(parent, name);
        if (protocol == Protocol.SFTP) sftp.mkdir(path);
        else if (!ftp.makeDirectory(path)) throw new IOException("Could not create folder: " + ftp.getReplyString());
    }

    public synchronized void delete(RemoteEntry entry) throws IOException {
        ensureConnected();
        boolean ok;
        if (protocol == Protocol.SFTP) {
            if (entry.directory()) sftp.rmdir(entry.path()); else sftp.rm(entry.path());
            return;
        }
        ok = entry.directory() ? ftp.removeDirectory(entry.path()) : ftp.deleteFile(entry.path());
        if (!ok) throw new IOException("Delete failed: " + ftp.getReplyString());
    }

    /** Recursively removes a remote file or directory. */
    public synchronized void deleteRecursively(RemoteEntry entry) throws IOException {
        ensureConnected();
        if (entry.directory()) {
            for (RemoteEntry child : list(entry.path())) deleteRecursively(child);
        }
        delete(entry);
    }

    /** Recursively uploads a local directory, preserving its directory structure. */
    public synchronized void uploadDirectory(Path localDirectory, String remoteDirectory) throws IOException {
        ensureConnected();
        if (!Files.isDirectory(localDirectory)) throw new IOException("Select a local folder.");
        try {
            createRemoteDirectory(remoteDirectory);
        } catch (IOException alreadyExistsOrDenied) {
            // Permit merging into an existing remote directory; listing it
            // distinguishes an existing accessible directory from a real failure.
            try { list(remoteDirectory); }
            catch (IOException notAnExistingDirectory) { throw alreadyExistsOrDenied; }
        }
        try (var children = Files.list(localDirectory)) {
            for (Path child : children.toList()) {
                String childRemote = join(remoteDirectory, child.getFileName().toString());
                if (Files.isDirectory(child)) uploadDirectory(child, childRemote);
                else upload(child, childRemote);
            }
        }
    }

    /** Returns the total byte size of a remote file tree. */
    public synchronized long remoteDirectorySize(String remoteDirectory) throws IOException {
        ensureConnected();
        long total = 0L;
        for (RemoteEntry child : list(remoteDirectory)) {
            total += child.directory() ? remoteDirectorySize(child.path()) : child.size();
        }
        return total;
    }

    /** Recursively downloads a remote directory, preserving its directory structure. */
    public synchronized void downloadDirectory(String remoteDirectory, Path localDirectory) throws IOException {
        downloadDirectory(remoteDirectory, localDirectory, ignored -> { });
    }

    public synchronized void downloadDirectory(String remoteDirectory, Path localDirectory,
                                               java.util.function.LongConsumer progress) throws IOException {
        ensureConnected();
        downloadDirectoryTracked(remoteDirectory, localDirectory, progress, new long[]{0L});
    }

    private synchronized void downloadDirectoryTracked(String remoteDirectory, Path localDirectory,
                                                        java.util.function.LongConsumer progress,
                                                        long[] totalTransferred) throws IOException {
        ensureConnected();
        Files.createDirectories(localDirectory);
        for (RemoteEntry child : list(remoteDirectory)) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Download cancelled.");
            Path localChild = localDirectory.resolve(child.name());
            if (child.directory()) {
                downloadDirectoryTracked(child.path(), localChild, progress, totalTransferred);
            } else {
                long[] previousFileBytes = {0L};
                download(child.path(), localChild, bytes -> {
                    totalTransferred[0] += bytes - previousFileBytes[0];
                    previousFileBytes[0] = bytes;
                    progress.accept(totalTransferred[0]);
                });
            }
        }
    }

    private void createRemoteDirectory(String path) throws IOException {
        if (protocol == Protocol.SFTP) sftp.mkdir(path);
        else if (!ftp.makeDirectory(path)) throw new IOException("Could not create folder: " + ftp.getReplyString());
    }

    public synchronized void rename(RemoteEntry entry, String newName) throws IOException {
        ensureConnected();
        int slash = entry.path().lastIndexOf('/');
        String parent = slash <= 0 ? "/" : entry.path().substring(0, slash);
        String target = join(parent, newName);
        if (protocol == Protocol.SFTP) sftp.rename(entry.path(), target);
        else if (!ftp.rename(entry.path(), target)) throw new IOException("Rename failed: " + ftp.getReplyString());
    }

    private void ensureConnected() throws IOException {
        boolean connected = protocol == Protocol.SFTP ? ssh != null && ssh.isConnected() && sftp != null
                : ftp != null && ftp.isConnected();
        if (!connected) throw new IOException("Not connected to a remote server.");
    }

    private static String join(String parent, String child) {
        if (parent == null || parent.isBlank() || "/".equals(parent)) return "/" + child;
        return parent.endsWith("/") ? parent + child : parent + "/" + child;
    }

    @Override public void close() {
        try { if (activeDownloadStream != null) activeDownloadStream.close(); } catch (IOException ignored) { }
        try { if (sftp != null) sftp.close(); } catch (IOException ignored) { }
        try { if (ssh != null) ssh.disconnect(); } catch (IOException ignored) { }
        try { if (ftp != null && ftp.isConnected()) ftp.disconnect(); } catch (IOException ignored) { }
        sftp = null; ssh = null; ftp = null;
    }

    /** Keeps FTP reply-code handling isolated from protocol-specific UI code. */
    private static final class FTPReplyUtil {
        private static boolean isPositiveCompletion(int code) {
            return org.apache.commons.net.ftp.FTPReply.isPositiveCompletion(code);
        }
    }
}
