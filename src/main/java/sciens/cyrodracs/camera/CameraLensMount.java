package sciens.cyrodracs.camera;

import jakarta.persistence.*;

@Entity
@Table(name = "CAMERA_LENS_MOUNT")
public class CameraLensMount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name")
    private String name;

    /** The mount's designer; empty for mounts from the lens source. */
    @ManyToOne
    @JoinColumn(name = "producer_id")
    private CameraProducer producer;

    /** How the lens attaches (lenses.md L3.5). */
    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private CameraLensMountKind kind;

    /** Flange distance in mm, only where known. */
    @Column(name = "flange_mm")
    private Double flangeMm;

    @Column(name = "from_year")
    private Integer fromYear;

    @Column(name = "to_year")
    private Integer toYear;

    /** {@code mount:<id>} for mounts from the lens source. */
    @Column(name = "source_key")
    private String sourceKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public CameraProducer getProducer() { return producer; }
    public void setProducer(CameraProducer producer) { this.producer = producer; }

    public CameraLensMountKind getKind() { return kind; }
    public void setKind(CameraLensMountKind kind) { this.kind = kind; }

    public Double getFlangeMm() { return flangeMm; }
    public void setFlangeMm(Double flangeMm) { this.flangeMm = flangeMm; }

    public Integer getFromYear() { return fromYear; }
    public void setFromYear(Integer fromYear) { this.fromYear = fromYear; }

    public Integer getToYear() { return toYear; }
    public void setToYear(Integer toYear) { this.toYear = toYear; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
