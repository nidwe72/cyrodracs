package sciens.cyrodracs.camera;

import jakarta.persistence.*;
import java.time.YearMonth;

@Entity
@Table(name = "CAMERA_PRODUCER")
public class CameraProducer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name")
    private String name;

    @Column(name = "foundation_year")
    @Convert(converter = YearMonthConverter.class)
    private YearMonth foundationYear;

    @Column(name = "shutdown_year")
    @Convert(converter = YearMonthConverter.class)
    private YearMonth shutdownYear;

    /**
     * The company that has this role (lenses.md L3.4). Added in lens phase
     * L1 next to the old fields, which leave in L3c (expand, then contract).
     */
    @ManyToOne
    @JoinColumn(name = "company_id")
    private PhotoEquipmentCompany company;

    /** Start of the role: the company's {@code camera_from}. */
    @Column(name = "from_year")
    private Integer fromYear;

    /** End of the role; empty: ongoing. */
    @Column(name = "to_year")
    private Integer toYear;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public YearMonth getFoundationYear() { return foundationYear; }
    public void setFoundationYear(YearMonth foundationYear) { this.foundationYear = foundationYear; }

    public YearMonth getShutdownYear() { return shutdownYear; }
    public void setShutdownYear(YearMonth shutdownYear) { this.shutdownYear = shutdownYear; }

    public PhotoEquipmentCompany getCompany() { return company; }
    public void setCompany(PhotoEquipmentCompany company) { this.company = company; }

    public Integer getFromYear() { return fromYear; }
    public void setFromYear(Integer fromYear) { this.fromYear = fromYear; }

    public Integer getToYear() { return toYear; }
    public void setToYear(Integer toYear) { this.toYear = toYear; }
}
