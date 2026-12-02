// SPDX-License-Identifier: GPL-3.0-or-later
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

class VerifyIndex {
    public static void main(String[] args) throws Exception {
        String pin = System.getenv("FDROID_REPO_SHA256");
        if (pin == null || !pin.matches("(?i)[0-9a-f]{64}")) {
            throw new SecurityException("Configure FDROID_REPO_SHA256 with the repository certificate fingerprint");
        }
        try (JarFile jar = new JarFile(Path.of(args[0]).toFile(), true)) {
            var names = new HashSet<String>();
            for (JarEntry entry : Collections.list(jar.entries())) {
                String name = entry.getName();
                if (!names.add(name)) {
                    throw new SecurityException("Duplicate JAR entry");
                }
                if (entry.isDirectory() || name.startsWith("META-INF/")) {
                    continue;
                }
                if (!name.equals(args[1])) {
                    throw new SecurityException("Unexpected index payload");
                }
                try (var content = jar.getInputStream(entry)) {
                    content.transferTo(OutputStream.nullOutputStream());
                }
                CodeSigner[] signers = entry.getCodeSigners();
                if (signers == null || signers.length != 1) {
                    throw new SecurityException("Missing or ambiguous index signature");
                }
                var cert = signers[0].getSignerCertPath().getCertificates().get(0);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
                if (!pin.equalsIgnoreCase(HexFormat.of().formatHex(digest))) {
                    throw new SecurityException("Unexpected repository certificate");
                }
            }
            if (!names.contains(args[1])) {
                throw new SecurityException("Missing index payload");
            }
        }
    }
}
