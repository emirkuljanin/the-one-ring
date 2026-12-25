package emirkuljanin.one.ring.core.log

import kotlin.test.Test

class IosLogTest {
    /** NSLog would read memory that isn't there. */
    @Test
    fun aPercentSignIsNoPlaceholder() = IosLog().debug("test", "half done, %@ %s %n %")
}
