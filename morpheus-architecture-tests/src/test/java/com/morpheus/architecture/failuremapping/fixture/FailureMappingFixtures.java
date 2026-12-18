package com.morpheus.architecture.failuremapping.fixture;

import com.morpheus.api.transport.MorpheusHttpFailureResponses;
import com.morpheus.api.transport.UnforeseenFailureTrace;
import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.saved.SavedViewConflictException;
import com.morpheus.application.store.KnowledgeStoreException;

import java.io.IOException;
import java.io.StringReader;

/**
 * Compiled shapes the failure-mapping rules must judge, one per nested class. They are never run: the rules read their
 * bytecode, and {@code HttpFailureStatusMappingArchitectureTest} names which ones they must refuse.
 */
public final class FailureMappingFixtures {

    private FailureMappingFixtures() {
    }

    public static final class CatchesAStateConflictItself {
        int handle(Runnable route) {
            try {
                route.run();
                return 200;
            } catch (IllegalStateException conflict) {
                return 409;
            }
        }
    }

    public static final class CatchesAStorageFailureItself {
        int handle(Runnable route) {
            try {
                route.run();
                return 200;
            } catch (KnowledgeStoreException conflict) {
                return 409;
            }
        }
    }

    public static final class CatchesAPublishedHistoryFailureItself {
        int handle(Runnable route) {
            try {
                route.run();
                return 200;
            } catch (PublishedHistoryException | IllegalArgumentException conflict) {
                return 409;
            }
        }
    }

    public static final class CatchesASubTypeOfAStateConflictItself {
        int handle(Runnable route) {
            try {
                route.run();
                return 200;
            } catch (SavedViewConflictException conflict) {
                return 409;
            }
        }
    }

    public static final class TracesAnUnforeseenFailureItself {
        int handle(Runnable route, OperationalRecorder recorder) {
            try {
                route.run();
                return 200;
            } catch (RuntimeException failure) {
                UnforeseenFailureTrace.record(recorder, failure);
                return 500;
            }
        }
    }

    public static final class AsksTheTable {
        int handle(Runnable route, MorpheusHttpFailureResponses failureResponses) {
            try {
                route.run();
                return 200;
            } catch (RuntimeException failure) {
                return failureResponses.answer(failure, "/api/v1").status();
            }
        }
    }

    public static final class CatchesWhatIsNotACommonFailure {
        int handle(Runnable route) {
            try (StringReader body = new StringReader("{}")) {
                route.run();
                return body.read();
            } catch (IOException unreadable) {
                return 400;
            } catch (Exception other) {
                return 500;
            }
        }
    }
}
