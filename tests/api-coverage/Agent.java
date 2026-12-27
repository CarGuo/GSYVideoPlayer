package gsy.test.coverage;

import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** 17.0.0. Observe old JVM descriptors, including methods filtered from line coverage. */
public final class Agent implements ClassFileTransformer {
    private final Set<String> targets;

    private Agent(Path path) throws IOException {
        targets = new HashSet<>(Files.readAllLines(path));
        if (targets.isEmpty()) throw new IOException("Empty GSY API signature set");
    }

    public static void premain(String path, Instrumentation instrumentation) throws Exception {
        Path out = Files.createDirectories(Path.of(path));
        Path home = Path.of(Agent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        Agent agent = new Agent(home.resolve("targets.tsv"));
        // Boot-Class-Path contains only the collector, never ASM, JUnit or SDK classes.
        if (Recorder.class.getClassLoader() != null) throw new IllegalStateException("Collector is not shared");
        Path file = out.resolve("hits-" + ProcessHandle.current().pid() + ".tsv");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                Files.write(file, Recorder.snapshot());
            } catch (IOException error) {
                throw new IllegalStateException("Cannot write API coverage", error);
            }
        }, "GSY API coverage"));
        instrumentation.addTransformer(agent);
    }

    private static boolean inScope(String name) {
        return name != null && (name.startsWith("com/shuyu/") || name.startsWith("com/danikula/")
            || name.startsWith("tv/danmaku/ijk/media/exo2/") || name.startsWith("moe/codeest/")
            || name.startsWith("shuyu/com/") || name.startsWith("io/antmedia/")
            || name.startsWith("com/example/gsyvideoplayer/"));
    }

    @Override public byte[] transform(ClassLoader loader, String owner, Class<?> redefined,
                                      ProtectionDomain domain, byte[] bytes) {
        if (!inScope(owner)) return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            class Visitor extends ClassVisitor {
                boolean changed;
                Visitor() { super(Opcodes.ASM9, writer); }

                @Override public MethodVisitor visitMethod(int access, String name, String type,
                        String generic, String[] exceptions) {
                    MethodVisitor original = super.visitMethod(access, name, type, generic, exceptions);
                    if ((access & (Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) != 0) return original;
                    return new MethodVisitor(Opcodes.ASM9, original) {
                        private void note(String kind, String clazz, String method, String descriptor) {
                            String key = clazz + "\t" + method + "\t" + descriptor;
                            if (!targets.contains(key)) return;
                            changed = true;
                            // A balanced push/call leaves receiver, arguments and return value alone.
                            // No user values or object references cross a loader boundary.
                            mv.visitLdcInsn(kind + "\t" + key);
                            mv.visitMethodInsn(Opcodes.INVOKESTATIC, "gsy/test/coverage/Recorder",
                                "hit", "(Ljava/lang/String;)V", false);
                        }
                        @Override public void visitInsn(int op) {
                            if (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) note("N", owner, name, type);
                            super.visitInsn(op);
                        }
                        @Override public void visitMethodInsn(int opcode, String target, String method,
                                String descriptor, boolean iface) {
                            super.visitMethodInsn(opcode, target, method, descriptor, iface);
                            if (!inScope(target)) return;
                            // Only normal returns prove that interface dispatch completed.
                            String kind = opcode == Opcodes.INVOKEINTERFACE ? "I"
                                : opcode == Opcodes.INVOKESTATIC ? "S"
                                : opcode == Opcodes.INVOKEVIRTUAL ? "V" : "P";
                            note(kind, target, method, descriptor);
                        }
                    };
                }
            }
            Visitor visitor = new Visitor();
            reader.accept(visitor, 0);
            return visitor.changed ? writer.toByteArray() : null;
        } catch (RuntimeException | LinkageError error) {
            // The JVM tolerates transformer failures. Make them visible to the report instead.
            Recorder.hit("!\t" + owner + "\t" + error.getClass().getName());
            return null;
        }
    }
}
