package oap.ws.account.testing.migration;

import io.flamingock.api.annotations.EnableFlamingock;
import io.flamingock.api.annotations.Stage;

/**
 * Flamingock pipeline of the oap-account test changes (compile-time, flamingock-processor).
 * Applied by {@code oap-storage-mongo.mongo-client} with {@code migrations = true}.
 */
@EnableFlamingock( stages = {
    @Stage( name = "oap-account-test", location = "oap.ws.account.testing.migration" )
} )
public final class AccountTestMigrations {
    private AccountTestMigrations() {
    }
}
