package sciens.cyrodracs.camera;

import jakarta.persistence.*;

/**
 * One version of a lens model, between model and lens (lenses.md L18.5,
 * decisions VK, VF; V0030). Each model has one version {@code <model key>/v1}
 * until the export brings the real ones (B3). The label shown in selects and
 * tables is computed, not stored: the model name, plus " · " and the
 * {@link #name} when it is not empty (VN).
 */
@Entity
@Table(name = "CAMERA_LENS_VERSION",
        indexes = @Index(name = "idx_camera_lens_version_model", columnList = "model_id"))
public class CameraLensVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "model_id", nullable = false)
    private CameraLensModel model;

    /** Optional, English, e.g. "II" (VN, DS2); empty for the one version of A3a-1. */
    @Column(name = "name")
    private String name;

    /** Plain text, e.g. a built-in hood (VNO). */
    @Column(name = "note", length = 1000)
    private String note;

    /*
     * Dating (decision MDT): the same eight fields as on the model. Empty
     * until the export brings real versions with years; until then the
     * model dating is the one to edit (VY).
     */

    @Column(name = "from_earliest")
    private Integer fromEarliest;

    @Column(name = "from_latest")
    private Integer fromLatest;

    /** Required, false by default. */
    @Column(name = "from_circa", nullable = false)
    private Boolean fromCirca = false;

    @Column(name = "to_earliest")
    private Integer toEarliest;

    @Column(name = "to_latest")
    private Integer toLatest;

    /** Required, false by default. */
    @Column(name = "to_ongoing", nullable = false)
    private Boolean toOngoing = false;

    /** Required, UNKNOWN by default (ND2). */
    @Enumerated(EnumType.STRING)
    @Column(name = "dating_certainty", nullable = false)
    private Certainty datingCertainty = Certainty.UNKNOWN;

    @Column(name = "dating_reason")
    private String datingReason;

    /** {@code <model key>/v<n>} (L18.18). */
    @Column(name = "source_key")
    private String sourceKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public CameraLensModel getModel() { return model; }
    public void setModel(CameraLensModel model) { this.model = model; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public Integer getFromEarliest() { return fromEarliest; }
    public void setFromEarliest(Integer fromEarliest) { this.fromEarliest = fromEarliest; }

    public Integer getFromLatest() { return fromLatest; }
    public void setFromLatest(Integer fromLatest) { this.fromLatest = fromLatest; }

    public Boolean getFromCirca() { return fromCirca; }
    public void setFromCirca(Boolean fromCirca) { this.fromCirca = fromCirca; }

    public Integer getToEarliest() { return toEarliest; }
    public void setToEarliest(Integer toEarliest) { this.toEarliest = toEarliest; }

    public Integer getToLatest() { return toLatest; }
    public void setToLatest(Integer toLatest) { this.toLatest = toLatest; }

    public Boolean getToOngoing() { return toOngoing; }
    public void setToOngoing(Boolean toOngoing) { this.toOngoing = toOngoing; }

    public Certainty getDatingCertainty() { return datingCertainty; }
    public void setDatingCertainty(Certainty datingCertainty) { this.datingCertainty = datingCertainty; }

    public String getDatingReason() { return datingReason; }
    public void setDatingReason(String datingReason) { this.datingReason = datingReason; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
