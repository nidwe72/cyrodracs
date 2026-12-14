package sciens.cyrodracs.camera;

import jakarta.persistence.*;

/**
 * One lens per mount: what was sold and what someone owns (lenses.md
 * L3.7). At most one lens per model and mount.
 */
@Entity
@Table(name = "CAMERA_LENS",
        indexes = {
                @Index(name = "idx_camera_lens_model", columnList = "model_id"),
                @Index(name = "idx_camera_lens_mount", columnList = "mount_id")},
        uniqueConstraints = @UniqueConstraint(name = "uk_camera_lens_model_mount",
                columnNames = {"model_id", "mount_id"}))
public class CameraLens {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "model_id", nullable = false)
    private CameraLensModel model;

    /** Empty: mount unknown. */
    @ManyToOne
    @JoinColumn(name = "mount_id")
    private CameraLensMount mount;

    @Column(name = "from_year")
    private Integer fromYear;

    @Column(name = "to_year")
    private Integer toYear;

    @Enumerated(EnumType.STRING)
    @Column(name = "mount_certainty")
    private MountCertainty mountCertainty;

    /** {@code lens:<lens id>@<mount id>}, or {@code @none} without mount (L16). */
    @Column(name = "source_key")
    private String sourceKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public CameraLensModel getModel() { return model; }
    public void setModel(CameraLensModel model) { this.model = model; }

    public CameraLensMount getMount() { return mount; }
    public void setMount(CameraLensMount mount) { this.mount = mount; }

    public Integer getFromYear() { return fromYear; }
    public void setFromYear(Integer fromYear) { this.fromYear = fromYear; }

    public Integer getToYear() { return toYear; }
    public void setToYear(Integer toYear) { this.toYear = toYear; }

    public MountCertainty getMountCertainty() { return mountCertainty; }
    public void setMountCertainty(MountCertainty mountCertainty) { this.mountCertainty = mountCertainty; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
