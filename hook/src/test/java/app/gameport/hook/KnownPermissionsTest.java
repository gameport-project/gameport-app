package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class KnownPermissionsTest {
    private static final String MIC = "android.permission.RECORD_AUDIO";
    private static final String NEARBY = "android.permission.BLUETOOTH_CONNECT";
    private static final String EYES = "android.permission.EYE_TRACKING_FINE";

    private static KnownPermissions.State state(Set<String> declared, Set<String> granted) {
        return new KnownPermissions.State() {
            @Override public boolean declared(String permission) { return declared.contains(permission); }
            @Override public boolean granted(String permission) { return granted.contains(permission); }
        };
    }

    private static Set<String> set(String... names) { return new HashSet<>(Arrays.asList(names)); }

    @Test
    public void a_permission_the_manifest_does_not_declare_is_refused_without_asking() {
        int[] answers = KnownPermissions.answers(new String[] {EYES}, state(set(MIC, NEARBY), set(MIC, NEARBY)));
        assertArrayEquals(new int[] {KnownPermissions.DENIED}, answers);
    }

    @Test
    public void permissions_already_granted_are_granted_without_asking() {
        int[] answers = KnownPermissions.answers(new String[] {MIC, NEARBY}, state(set(MIC, NEARBY), set(MIC, NEARBY)));
        assertArrayEquals(new int[] {KnownPermissions.GRANTED, KnownPermissions.GRANTED}, answers);
    }

    @Test
    public void a_mix_of_granted_and_undeclared_keeps_the_order_asked() {
        int[] answers = KnownPermissions.answers(new String[] {EYES, MIC}, state(set(MIC), set(MIC)));
        assertArrayEquals(new int[] {KnownPermissions.DENIED, KnownPermissions.GRANTED}, answers);
    }

    @Test
    public void one_declared_permission_not_granted_yet_leaves_the_question_to_the_player() {
        assertNull(KnownPermissions.answers(new String[] {MIC}, state(set(MIC), set())));
        assertNull(KnownPermissions.answers(new String[] {EYES, MIC, NEARBY}, state(set(MIC, NEARBY), set(NEARBY))));
    }

    @Test
    public void an_unusual_request_is_left_to_the_system() {
        KnownPermissions.State all = state(set(MIC), set(MIC));
        assertNull(KnownPermissions.answers(null, all));
        assertNull(KnownPermissions.answers(new String[0], all));
        assertNull(KnownPermissions.answers(new String[] {MIC, null}, all));
        assertNull(KnownPermissions.answers(new String[] {""}, all));
        assertNull(KnownPermissions.answers(new String[] {MIC}, null));
    }
}
