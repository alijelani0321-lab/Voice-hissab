package com.example.voicecalculator

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class OrderItem(
    val name: String,
    val quantity: Double,
    val unitPrice: Double
) {
    val total: Double get() = quantity * unitPrice
}

class OrderAdapter(
    private val items: MutableList<OrderItem>,
    private val onDelete: (Int) -> Unit
) : RecyclerView.Adapter<OrderAdapter.OrderVH>() {
    class OrderVH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvItemName)
        val tvDetail: TextView = view.findViewById(R.id.tvItemDetail)
        val tvTotal: TextView = view.findViewById(R.id.tvItemTotal)
        val btnDelete: Button = view.findViewById(R.id.btnDeleteItem)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OrderVH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_order, parent, false)
        return OrderVH(view)
    }

    override fun onBindViewHolder(holder: OrderVH, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name
        holder.tvDetail.text = "${item.quantity} × ${item.unitPrice}"
        holder.tvTotal.text = "${item.total}"
        holder.btnDelete.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onDelete(pos)
        }
    }

    override fun getItemCount(): Int = items.size
}
