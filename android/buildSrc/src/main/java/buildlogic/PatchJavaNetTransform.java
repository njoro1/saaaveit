package buildlogic;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.gradle.api.artifacts.transform.InputArtifact;
import org.gradle.api.artifacts.transform.TransformAction;
import org.gradle.api.artifacts.transform.TransformOutputs;
import org.gradle.api.artifacts.transform.TransformParameters;
import org.gradle.api.file.FileSystemLocation;
import org.gradle.api.provider.Provider;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Rewrites Java 10+ {@code java.net} charset overloads in NewPipeExtractor.
 *
 * <p>{@code URLDecoder.decode(String, Charset)} and {@code URLEncoder.encode(String, Charset)}
 * only exist on Android from API 33, and core library desugaring does not retarget
 * {@code java.net}. Calls are redirected to {@code io.saaaveit.app.engine.compat.JavaNetCompat},
 * which uses the {@code String} charset overloads that every supported API level has.</p>
 *
 * <p>This is an artifact transform rather than an AGP ASM instrumentation because buildSrc
 * classes are loaded in a parent classloader that cannot see AGP's instrumentation API.</p>
 */
public abstract class PatchJavaNetTransform
        implements TransformAction<PatchJavaNetTransform.Parameters> {

    public interface Parameters extends TransformParameters {}

    private static final String CHARSET_OVERLOAD =
            "(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;";
    private static final String COMPAT_OWNER = "io/saaaveit/app/engine/compat/JavaNetCompat";

    @InputArtifact
    public abstract Provider<FileSystemLocation> getInputArtifact();

    @Override
    public void transform(final TransformOutputs outputs) {
        final File input = getInputArtifact().get().getAsFile();
        final File output = outputs.file(input.getName());
        boolean changed = false;
        try (JarFile jar = new JarFile(input);
                JarOutputStream out = new JarOutputStream(
                        new java.io.BufferedOutputStream(new java.io.FileOutputStream(output)))) {
            final Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                final JarEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    out.putNextEntry(new ZipEntry(entry.getName()));
                    out.closeEntry();
                    continue;
                }
                final byte[] bytes = readAll(jar.getInputStream(entry));
                byte[] result = bytes;
                if (entry.getName().endsWith(".class")) {
                    try {
                        result = patch(bytes);
                    } catch (RuntimeException e) {
                        // Leave anything we cannot parse untouched; D8 will surface real problems.
                        result = bytes;
                    }
                    if (result != bytes) {
                        changed = true;
                    }
                }
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(result);
                out.closeEntry();
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to patch " + input, e);
        }
        if (!changed) {
            // Not the extractor jar (or nothing to rewrite); keep the output byte-identical.
            // Gradle requires an output file, which we already produced above.
        }
    }

    private static byte[] patch(final byte[] classBytes) {
        final ClassReader reader = new ClassReader(classBytes);
        final ClassWriter writer = new ClassWriter(reader, 0);
        final boolean[] patched = {false};
        final ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(
                    final int access,
                    final String name,
                    final String descriptor,
                    final String signature,
                    final String[] exceptions) {
                final MethodVisitor delegate =
                        super.visitMethod(access, name, descriptor, signature, exceptions);
                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public void visitMethodInsn(
                            final int opcode,
                            final String owner,
                            final String methodName,
                            final String methodDescriptor,
                            final boolean isInterface) {
                        final String compatName;
                        if (opcode == Opcodes.INVOKESTATIC
                                && owner.equals("java/net/URLDecoder")
                                && methodName.equals("decode")
                                && methodDescriptor.equals(CHARSET_OVERLOAD)) {
                            compatName = "decode";
                        } else if (opcode == Opcodes.INVOKESTATIC
                                && owner.equals("java/net/URLEncoder")
                                && methodName.equals("encode")
                                && methodDescriptor.equals(CHARSET_OVERLOAD)) {
                            compatName = "encode";
                        } else {
                            super.visitMethodInsn(
                                    opcode, owner, methodName, methodDescriptor, isInterface);
                            return;
                        }
                        patched[0] = true;
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC, COMPAT_OWNER, compatName,
                                CHARSET_OVERLOAD, false);
                    }
                };
            }
        };
        reader.accept(visitor, 0);
        return patched[0] ? writer.toByteArray() : classBytes;
    }

    private static byte[] readAll(final InputStream in) throws IOException {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        final byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }
}
