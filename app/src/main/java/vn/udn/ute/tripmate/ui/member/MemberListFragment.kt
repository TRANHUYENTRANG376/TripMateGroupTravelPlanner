package vn.udn.ute.tripmate.ui.member

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** H-05: Room-backed members, 2 ViewTypes (section header/member). */
class MemberListFragment : MemberRoomDialog() {
    private lateinit var listView: ListView
    private lateinit var status: TextView

    companion object {
        fun newInstance(tripId: Long, currentUserId: Long) = MemberListFragment().apply {
            arguments = MemberRoomDialog.arguments(tripId, currentUserId)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(16, 16, 16, 16)
            addView(ctx.memberText("THÀNH VIÊN CHUYẾN ĐI", 22f, true))
            status = ctx.memberText("Đang tải dữ liệu Room…")
            addView(status)
            addView(ctx.memberButton("Mã QR mời tham gia") {
                InviteQrFragment.newInstance(tripId).show(childFragmentManager, "invite_qr")
            })
            addView(ctx.memberButton("Tham gia bằng mã") {
                JoinCodeFragment.newInstance(actorUserId).show(childFragmentManager, "join_code")
            })
            addView(ctx.memberButton("Quét QR từ ảnh") {
                ScanQrFragment.newInstance(actorUserId, tripId).show(childFragmentManager, "scan_qr")
            })
            addView(ctx.memberButton("Làm mới danh sách") { render() })
            listView = ListView(ctx).apply {
                dividerHeight = 1
                setBackgroundColor(Color.WHITE)
            }
            addView(listView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        childFragmentManager.setFragmentResultListener("member_changed", viewLifecycleOwner) { _, _ ->
            render()
        }
        render()
    }

    private fun render(): Unit = task {
        val rows = repository.members(tripId, actorUserId)
        val leader = repository.isLeader(tripId, actorUserId)
        if (!isAdded) return@task
        status.text = "${rows.size} thành viên • ${if (leader) "Trưởng nhóm" else "Thành viên"}"
        val items = mutableListOf<Item>()
        items.add(Item.Header("ĐÃ DUYỆT"))
        rows.filter { it.membership.joinStatus == "APPROVED" }
            .forEach { items.add(Item.Person(it)) }
        items.add(Item.Header("CHỜ DUYỆT"))
        rows.filter { it.membership.joinStatus == "PENDING" }
            .forEach { items.add(Item.Person(it)) }
        listView.adapter = MemberAdapter(items, leader)
    }

    private sealed interface Item {
        data class Header(val caption: String) : Item
        data class Person(val value: MemberPollRepository.MemberRow) : Item
    }

    private inner class MemberAdapter(
        private val rows: List<Item>,
        private val leader: Boolean
    ) : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Item.Header) 0 else 1

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val ctx = requireContext()
            return when (val item = rows[position]) {
                is Item.Header -> ctx.memberText(item.caption, 18f, true)
                is Item.Person -> LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(12, 8, 12, 12)
                    val member = item.value.membership
                    addView(ctx.memberText(item.value.name, 16f, true))
                    val state = if (member.isActive) "Đang tham gia" else "Đã rời / chưa duyệt"
                    val balance = if (member.joinStatus == "APPROVED")
                        " • Dư nợ: ${item.value.netBalance.asVnDong()}" else ""
                    addView(ctx.memberText("${member.role} • $state$balance", 13f))
                    if (member.joinStatus == "PENDING" && leader) {
                        addView(ctx.memberButton("Duyệt ${item.value.name}") {
                            task { repository.review(tripId, actorUserId, member.tripMemberId, true); render() }
                        })
                        addView(ctx.memberButton("Từ chối ${item.value.name}") {
                            task { repository.review(tripId, actorUserId, member.tripMemberId, false); render() }
                        })
                    }
                    if (member.userId == actorUserId && member.isActive && member.role != "LEADER") {
                        addView(ctx.memberButton("Rời nhóm") {
                            task {
                                repository.leave(tripId, actorUserId)
                                notify("Đã rời nhóm")
                                render()
                            }
                        })
                    }
                }
            }
        }
    }
}
