import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.InterfaceMethodRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.jar.JarFile;

/** Run with JDK 25 and one server's API and libraries on the classpath. */
class CheckLinks {
    public static void main(String[] args) throws Exception {
        var loader = CheckLinks.class.getClassLoader();
        var lookup = MethodHandles.publicLookup();
        int count = 0;
        try (var jar = new JarFile(args[0])) {
            for (var file : jar.stream().filter(f -> f.getName().endsWith(".class")).toList()) {
                var model = ClassFile.of().parse(jar.getInputStream(file).readAllBytes());
                for (var entry : model.constantPool()) {
                    if (!(entry instanceof MemberRefEntry ref)) continue;
                    String owner = ref.owner().asInternalName().replace('/', '.');
                    if (!owner.startsWith("org.bukkit.") && !owner.startsWith("net.kyori.")) continue;
                    Class<?> type = Class.forName(owner, false, loader);
                    String name = ref.name().stringValue();
                    String descriptor = ref.type().stringValue();
                    if (ref instanceof FieldRefEntry) {
                        // kGUI only references static API fields (enum constants).
                        var field = MethodType.fromMethodDescriptorString("()" + descriptor, loader);
                        lookup.findStaticGetter(type, name, field.returnType());
                    } else {
                        if (type.isInterface() != (ref instanceof InterfaceMethodRefEntry)) {
                            throw new IncompatibleClassChangeError(owner);
                        }
                        var method = MethodType.fromMethodDescriptorString(descriptor, loader);
                        if (name.equals("<init>")) {
                            lookup.findConstructor(type, method);
                        } else {
                            try {
                                lookup.findVirtual(type, name, method);
                            } catch (IllegalAccessException staticMethod) {
                                lookup.findStatic(type, name, method);
                            }
                        }
                    }
                    count++;
                }
            }
        }
        if (count == 0) throw new IllegalArgumentException("No API references in " + args[0]);
        System.out.println(count + " API references resolved in " + args[0]);
    }
}
