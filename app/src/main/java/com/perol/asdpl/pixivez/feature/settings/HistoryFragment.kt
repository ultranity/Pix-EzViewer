package com.perol.asdpl.pixivez.feature.settings

import android.app.ActivityOptions
import android.os.Bundle
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentHistoryBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.launch

class HistoryFragment : Fragment() {
    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val historyMViewModel: HistoryViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHistoryBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerview.layoutManager =
            GridLayoutManager(requireContext(), 2 * resources.configuration.orientation)
        val historyAdapter =
            HistoryAdapter(
                onClick = { item, view ->
                    val options =
                        if (appSettings.animation) {
                            ActivityOptions
                                .makeSceneTransitionAnimation(
                                    requireActivity(),
                                    Pair(view, "shared_element_container"),
                                ).toBundle()
                        } else {
                            null
                        }
                    if (item.isUser) {
                        UserMActivity.start(requireContext(), item.id, options)
                    } else {
                        PictureActivity.start(requireContext(), item.id, options = options)
                    }
                },
                onLongClick = { item ->
                    MaterialDialogs(requireContext()).show {
                        setTitle(R.string.confirm_title)
                        confirmButton { _, _ -> historyMViewModel.deleteSelect(item) }
                    }
                },
            )
        binding.recyclerview.adapter = historyAdapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                historyMViewModel.history.collect { items ->
                    historyAdapter.submitList(items)
                }
            }
        }
        binding.fab.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setTitle(R.string.clearhistory)
                confirmButton { _, _ ->
                    historyMViewModel.clearHistory()
                }
            }
        }
    }

    override fun onDestroyView() {
        binding.recyclerview.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
