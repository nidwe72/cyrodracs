package sciens.cyrodracs.testsupport;

/**
 * Rows of the test database (the UI-test snapshot) that tests find without
 * a name: producers and mounts are found by source key (lenses.md L3.1),
 * e.g. {@code producerRepo.findByCompanySourceKey("maker:fujifilm")},
 * {@code mountRepo.findBySourceKey("mount:m42")}. Names change with the
 * lens data (Fuji → Fujifilm, F-Mount → Nikon F), source keys do not.
 */
public final class KnownRows {

    /**
     * The mount X-Mount (producer Fuji) has no source key: whether it is
     * Fujica X or Fujifilm X is open (lenses.md L5.6). Its id in the snapshot.
     */
    public static final long X_MOUNT_ID = 3L;

    private KnownRows() {}
}
