package com.covidthreads.model;

public class CasoRecord {
    public String date;
    public String state;
    public String city;
    public String placeType;
    public int confirmed;
    public int deaths;
    public boolean isLast;
    public double deathRate;

    public CasoRecord(String date, String state, String city, String placeType,
                      int confirmed, int deaths, boolean isLast, double deathRate) {
        this.date      = date;
        this.state     = state;
        this.city      = city;
        this.placeType = placeType;
        this.confirmed = confirmed;
        this.deaths    = deaths;
        this.isLast    = isLast;
        this.deathRate = deathRate;
    }

    public String toJson() {
        return String.format(
            "{\"date\":\"%s\",\"state\":\"%s\",\"city\":\"%s\",\"placeType\":\"%s\"," +
            "\"confirmed\":%d,\"deaths\":%d,\"isLast\":%b,\"deathRate\":%.4f}",
            date, state, city, placeType, confirmed, deaths, isLast, deathRate
        );
    }
}
