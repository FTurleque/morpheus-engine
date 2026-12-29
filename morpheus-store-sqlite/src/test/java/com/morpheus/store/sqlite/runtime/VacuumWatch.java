package com.morpheus.store.sqlite.runtime;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;

/** A connection that runs what a test gives it around the execution of its prepared statements. */
final class VacuumWatch {
    private VacuumWatch() {
    }

    @FunctionalInterface
    interface Step {
        void run() throws Exception;
    }

    static Connection around(Connection connection, Step before, Step after) {
        return (Connection) Proxy.newProxyInstance(VacuumWatch.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, arguments) -> {
                    Object result = invoke(connection, method, arguments);
                    return method.getName().equals("prepareStatement")
                            ? around((PreparedStatement) result, before, after) : result;
                });
    }

    private static PreparedStatement around(PreparedStatement statement, Step before, Step after) {
        return (PreparedStatement) Proxy.newProxyInstance(
                VacuumWatch.class.getClassLoader(), new Class<?>[]{PreparedStatement.class},
                (proxy, method, arguments) -> {
                    if (!method.getName().equals("execute")) {
                        return invoke(statement, method, arguments);
                    }
                    before.run();
                    Object result = invoke(statement, method, arguments);
                    after.run();
                    return result;
                });
    }

    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}
