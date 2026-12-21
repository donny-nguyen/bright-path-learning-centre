package vn.brightpath.booking.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Tutor {
    @Id
    private String id;
    private String name;
    private String subject;
    private String phone;

    protected Tutor() {}

    public String getId() { return id; }
    public String getName() { return name; }
    public String getSubject() { return subject; }
}
