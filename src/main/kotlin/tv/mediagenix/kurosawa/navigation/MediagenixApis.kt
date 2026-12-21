package tv.mediagenix.kurosawa.navigation

import tv.mediagenix.kurosawa.dynamic.ResourceNode

/** Resource names from the inspected Sport contract (sports/operation-coverage.json in tests). */
public class SportsApi(resource: ResourceNode) : ApiNamespace(resource) {
    public val leagues by endpoint()
    public val seasons by endpoint()
    public val sportEvents by endpoint()
    public val teams by endpoint()
    public val players by endpoint()
    public val contents by endpoint()
    public val healthcheck by endpoint()
    public val sportKinds by endpoint()
    public val locations by endpoint()
    public val countries by endpoint()
    public val eventStatus by endpoint()
    public val eventDays by endpoint()
    public val ruleSets by endpoint()
    public val leagueStatus by endpoint()
    public val seasonStatus by endpoint()
    public val durationStructures by endpoint()
    public val subTypes by endpoint()
}

/** JSON resources from Trailer API 1.5.4, documentation release 112026_r9. */
public class TrailerApi(resource: ResourceNode) : ApiNamespace(resource) {
    public val trailers by endpoint()
    public val trailerCampaigns by endpoint()
    public val crtAssignments by endpoint()
    public val trailerTypes by endpoint()
    public val versionTypes by endpoint()
    public val departments by endpoint()
    public val categories by endpoint()
    public val contentTargetGroups by endpoint()
    public val contentValues by endpoint("contentvalues")
    public val priorities by endpoint()
    public val targetGroups by endpoint()
    public val templates by endpoint()
    public val ancineClassifications by endpoint()
    public val healthcheck by endpoint()
}
