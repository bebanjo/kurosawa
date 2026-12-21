package tv.mediagenix.kurosawa.navigation

import tv.mediagenix.kurosawa.dynamic.ResourceNode
import kotlin.properties.ReadOnlyProperty

/** Optional named navigation over an existing resource, including all its root operations. */
public abstract class ApiNamespace(resource: ResourceNode) : ResourceNode(resource) {
    /** Uses the property name verbatim unless an exact wire path is supplied. Never performs HTTP. */
    protected fun endpoint(path: String? = null): ReadOnlyProperty<Any?, ResourceNode> =
        ReadOnlyProperty { _, property -> this[path ?: property.name] }
}
