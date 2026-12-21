package vn.brightpath.booking.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Room {
    @Id
    private String id;

    protected Room() {}

    public String getId() { return id; }
}
