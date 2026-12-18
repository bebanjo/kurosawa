package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.json.Jackson3ValueConverter
import tv.mediagenix.kurosawa.json.ValueConverter
import org.springframework.beans.factory.ListableBeanFactory
import org.springframework.beans.factory.config.ConfigurableBeanFactory
import org.springframework.util.ClassUtils

/** Optional mapper classes are resolved only at startup and only when on the application classpath. */
internal object MapperSelection {
    private val adapters = mapOf(
        "com.fasterxml.jackson.databind.ObjectMapper" to "tv.mediagenix.kurosawa.json.Jackson2ValueConverter",
        "tools.jackson.databind.ObjectMapper" to "tv.mediagenix.kurosawa.json.Jackson3ValueConverter",
    )

    fun select(beanName: String?, beans: ListableBeanFactory): ValueConverter {
        val loader = (beans as? ConfigurableBeanFactory)?.beanClassLoader ?: ClassUtils.getDefaultClassLoader()
        val candidates = adapters.keys.filter { ClassUtils.isPresent(it, loader) }.flatMap { className ->
            val mapperType = ClassUtils.forName(className, loader)
            beans.getBeanNamesForType(mapperType, true, false).map { it to mapperType }
        }.toMap()
        val selected = if (beanName != null) {
            require(candidates.containsKey(beanName)) { "kurosawa.json.mapper-bean must name a supported mapper bean" }
            beanName
        } else {
            require(candidates.size <= 1) {
                "Multiple JSON mappers found; select kurosawa.json.mapper-bean or provide a ValueConverter bean"
            }
            candidates.keys.singleOrNull() ?: return Jackson3ValueConverter()
        }
        val mapperType = candidates.getValue(selected)
        val adapter = ClassUtils.forName(adapters.getValue(mapperType.name), loader)
        return adapter.getConstructor(mapperType).newInstance(beans.getBean(selected)) as ValueConverter
    }
}
