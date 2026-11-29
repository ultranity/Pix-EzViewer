package com.perol.asdpl.pixivez.data

/** How the detail page loads related works without the user asking. */
internal enum class RelatedAutoLoad {
    /** Nothing loads until the user taps "related"; every page after that is loaded by hand. */
    Off,

    /** The first page loads once the related section comes into reach; later pages are loaded by hand. */
    FirstPage,

    /** The first page loads in reach, and later pages load while the user scrolls. */
    All,
}
