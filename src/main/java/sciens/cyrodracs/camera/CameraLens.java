package sciens.cyrodracs.camera;

import jakarta.persistence.*;

/**
 * One lens per mount: what was sold and what someone owns (lenses.md
 * L3.7). At most one lens per model, mount and application area (V0024,
 * decision UA).
 */
@Entity
@Table(name = "CAMERA_LENS",
        indexes = {
                @Index(name = "idx_camera_lens_model", columnList = "model_id"),
                @Index(name = "idx_camera_lens_mount", columnList = "mount_id")},
        uniqueConstraints = @UniqueConstraint(name = "uk_camera_lens_model_mount_area",
                columnNames = {"model_id", "mount_id", "application_area"}))
public class CameraLens {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "model_id", nullable = false)
    private CameraLensModel model;

    /** Empty only on a record made in the UI; the stored lenses with an unknown mount are on "Unknown mount" (V0024). */
    @ManyToOne
    @JoinColumn(name = "mount_id")
    private CameraLensMount mount;

    @Column(name = "from_year")
    private Integer fromYear;

    @Column(name = "to_year")
    private Integer toYear;

    /** How sure the sources are about the lens on this mount; required, UNKNOWN by default (V0026, ND2). */
    @Enumerated(EnumType.STRING)
    @Column(name = "mount_certainty", nullable = false)
    private Certainty mountCertainty = Certainty.UNKNOWN;

    /** What the lens is used for; required, CAMERA by default (ND2). */
    @Enumerated(EnumType.STRING)
    @Column(name = "application_area", nullable = false)
    private ApplicationArea applicationArea = ApplicationArea.CAMERA;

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

    public Certainty getMountCertainty() { return mountCertainty; }
    public void setMountCertainty(Certainty mountCertainty) { this.mountCertainty = mountCertainty; }

    public ApplicationArea getApplicationArea() { return applicationArea; }
    public void setApplicationArea(ApplicationArea applicationArea) { this.applicationArea = applicationArea; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
