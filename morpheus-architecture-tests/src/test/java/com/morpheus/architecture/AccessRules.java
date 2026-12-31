package com.morpheus.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnitAccess;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The predicates the rules of the suite share to name what a class calls or hands on as a reference.
 *
 * <p>An access to a code unit is a call of a method or a constructor, or a reference to one ({@code Type::method},
 * {@code Type::new}). A field access is none of these, so a field that bears the name of a forbidden method is not
 * refused. {@code CallBansSeeReferencesTest} refuses a ban that examines calls only.</p>
 */
public final class AccessRules {
    private static final String CONSTRUCTOR = "<init>";

    private AccessRules() {
    }

    /** A call or a reference whose target is a method, never a constructor, that the given condition accepts. */
    public static DescribedPredicate<JavaAccess<?>> methodWhere(
            String description, Predicate<JavaCodeUnitAccess<?>> condition) {
        return DescribedPredicate.describe(description,
                access -> access instanceof JavaCodeUnitAccess<?> codeUnitAccess
                        && !codeUnitAccess.getName().equals(CONSTRUCTOR)
                        && condition.test(codeUnitAccess));
    }

    /** Any method of that name, whatever its owner and its parameters. */
    public static DescribedPredicate<JavaAccess<?>> methodNamed(String name) {
        return methodWhere("a method named " + name, access -> access.getName().equals(name));
    }

    /** Every overload of that method of that owner. */
    public static DescribedPredicate<JavaAccess<?>> methodOf(Class<?> owner, String name) {
        return methodWhere(owner.getSimpleName() + "." + name,
                access -> access.getTargetOwner().getName().equals(owner.getName()) && access.getName().equals(name));
    }

    /** The one overload of that method of that owner which declares exactly these parameters. */
    public static DescribedPredicate<JavaAccess<?>> method(String owner, String name, Class<?>... parameters) {
        List<String> expected = Arrays.stream(parameters).map(Class::getName).toList();
        return methodWhere(owner + "." + name
                        + expected.stream().collect(Collectors.joining(", ", "(", ")")),
                access -> access.getTargetOwner().getName().equals(owner)
                        && access.getName().equals(name)
                        && parameterNames(access.getTarget()).equals(expected));
    }

    public static DescribedPredicate<JavaAccess<?>> method(Class<?> owner, String name, Class<?>... parameters) {
        return method(owner.getName(), name, parameters);
    }

    /** A constructor of a type the given condition accepts. */
    public static DescribedPredicate<JavaAccess<?>> constructorOf(String description, Predicate<JavaClass> type) {
        return DescribedPredicate.describe(description,
                access -> access instanceof JavaCodeUnitAccess<?>
                        && access.getName().equals(CONSTRUCTOR)
                        && type.test(access.getTargetOwner()));
    }

    /** Every call and every reference a class makes to a method or a constructor. */
    public static List<JavaCodeUnitAccess<?>> codeUnitAccessesFrom(JavaClass javaClass) {
        return javaClass.getAccessesFromSelf().stream()
                .filter(JavaCodeUnitAccess.class::isInstance)
                .<JavaCodeUnitAccess<?>>map(access -> (JavaCodeUnitAccess<?>) access)
                .toList();
    }

    private static List<String> parameterNames(AccessTarget.CodeUnitAccessTarget target) {
        return target.getRawParameterTypes().stream().map(JavaClass::getName).toList();
    }
}
