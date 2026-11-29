/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.objects

import com.perol.asdpl.pixivez.base.KotlinUtil.asMutableList
import com.perol.asdpl.pixivez.data.model.User

interface CopyFrom<T> {
    fun copyFrom(src: T)
}

open class CacheRepo<T : CopyFrom<T>> {
    private var objectStore = WeakValueLinkedHashMap<Int, T>(32)

    @Synchronized
    fun getAll(): MutableList<T> {
        return objectStore.values.asMutableList()
    }

    @Synchronized
    fun get(id: Int): T? {
        return objectStore[id]
    }

    @Synchronized
    open fun update(id: Int, t: T): T {
        // Hold a strong reference throughout the merge; the weak value can disappear
        // between a containsKey check and a second lookup.
        val cached = objectStore[id]
        if (cached != null) {
            if (cached !== t) cached.copyFrom(t)
            return cached
        }
        objectStore[id] = t
        return t
    }

    @Synchronized
    open fun clear() {
        // Replace the store, including its weak-reference queue and iteration chain.
        objectStore = WeakValueLinkedHashMap(32)
    }

    @Synchronized
    fun remove(id: Int) {
        objectStore.remove(id)
    }
}

object UserCacheRepo : CacheRepo<User>()
