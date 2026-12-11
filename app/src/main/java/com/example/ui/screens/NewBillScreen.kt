package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.R
import com.example.model.BillingCalculator
import com.example.model.BillingSummary
import com.example.model.DraftLineItem
import com.example.model.PaymentStatus
import com.example.model.ProductItem
import com.example.model.UiState
import com.example.viewmodel.DraftBillUiState

@Composable
fun NewBillScreen(
    draft: DraftBillUiState,
    summary: BillingSummary,
    productsState: UiState<List<ProductItem>>,
    onStartEditingCompany: () -> Unit,
    onSaveCompanyInfo: () -> Unit,
    onCompanyNameChange: (String) -> Unit,
    onCompanyPhoneChange: (String) -> Unit,
    onCompanyAddressChange: (String) -> Unit,
    onCustomerNameChange: (String) -> Unit,
    onCustomerPhoneChange: (String) -> Unit,
    onProductNameChange: (String) -> Unit,
    onProductQtyChange: (String) -> Unit,
    onStepProductQty: (Int) -> Unit,
    onProductPriceChange: (String) -> Unit,
    onToggleSaveToCatalog: (Boolean) -> Unit,
    onAddItem: () -> Unit,
    onQuickPickProduct: (ProductItem) -> Unit,
    onChangeItemQty: (String, Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onCostingChargeChange: (String) -> Unit,
    onAdvanceAmountChange: (String) -> Unit,
    onFillFullAdvance: () -> Unit,
    onNotesChange: (String) -> Unit,
    onClearBill: () -> Unit,
    onSubmitBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val catalogProducts = (productsState as? UiState.Success)?.data.orEmpty()
    val pendingPrice = draft.productPriceInput.toDoubleOrNull()
    val pendingQty = (draft.productQtyInput.toIntOrNull() ?: 1).coerceAtLeast(1)
    val pendingTotal = if (draft.productNameInput.isNotBlank() && pendingPrice != null) {
        pendingPrice * pendingQty
    } else null

    val effectiveSummary = if (draft.items.isEmpty() && pendingTotal != null) {
        BillingCalculator.calculateFromAmounts(
            subtotal = pendingTotal,
            costingCharge = draft.costingChargeInput.toDoubleOrNull() ?: 0.0,
            advanceAmount = draft.advanceAmountInput.toDoubleOrNull() ?: 0.0
        )
    } else {
        summary
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val showScrollDownHint by remember {
        derivedStateOf {
            listState.canScrollForward && listState.firstVisibleItemIndex < 3
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("new_bill_scroll_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 52.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
        item(key = "company_card") {
            // 0. Fixed Company Name, Address & Phone Number Card
            Card(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (!draft.isEditingCompany && draft.isCompanySaved) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Business,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (!draft.isEditingCompany && draft.isCompanySaved) {
                                        draft.companyName
                                    } else {
                                        stringResource(R.string.company_section_title)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!draft.isEditingCompany && draft.isCompanySaved) {
                                    val sub = listOf(draft.companyPhone, draft.companyAddress)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (!draft.isEditingCompany && draft.isCompanySaved) {
                            TextButton(
                                onClick = onStartEditingCompany,
                                modifier = Modifier.testTag("edit_company_button")
                            ) {
                                Text("Edit")
                            }
                        }
                    }

                    AnimatedVisibility(visible = draft.isEditingCompany) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = draft.companyName,
                                onValueChange = onCompanyNameChange,
                                label = { Text(stringResource(R.string.company_name_label)) },
                                placeholder = { Text("e.g. Bismillah Enterprise") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bill_company_name_input")
                            )
                            OutlinedTextField(
                                value = draft.companyPhone,
                                onValueChange = onCompanyPhoneChange,
                                label = { Text(stringResource(R.string.company_phone_label)) },
                                placeholder = { Text("e.g. 01700-000000") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bill_company_phone_input")
                            )
                            OutlinedTextField(
                                value = draft.companyAddress,
                                onValueChange = onCompanyAddressChange,
                                label = { Text(stringResource(R.string.company_address_label)) },
                                placeholder = { Text("e.g. Gulistan, Dhaka-1000") },
                                maxLines = 2,
                                leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bill_company_address_input")
                            )

                            Button(
                                onClick = onSaveCompanyInfo,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("save_fixed_company_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Company Info (Fixed)")
                            }
                        }
                    }
                }
            }
        }

        item(key = "customer_card") {
            // 1. Customer Name & Phone Number Card
            Card(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        icon = Icons.Filled.Person,
                        title = stringResource(R.string.customer_section_title)
                    )
                    OutlinedTextField(
                        value = draft.customerName,
                        onValueChange = onCustomerNameChange,
                        label = { Text(stringResource(R.string.customer_name_label)) },
                        placeholder = { Text("e.g. Rahim Traders") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.Person, contentDescription = null)
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_name_input")
                    )
                    OutlinedTextField(
                        value = draft.customerPhone,
                        onValueChange = onCustomerPhoneChange,
                        label = { Text(stringResource(R.string.customer_phone_label)) },
                        placeholder = { Text("e.g. 01711-000000") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.Phone, contentDescription = null)
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_phone_input")
                    )
                }
            }
        }

        item(key = "products_card") {
            // 2. Product & Product Price Entry Card
            Card(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        icon = Icons.Filled.ShoppingBag,
                        title = stringResource(R.string.products_section_title)
                    )

                    if (catalogProducts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Quick Pick Saved Products",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                catalogProducts.forEach { product ->
                                    AssistChip(
                                        onClick = { onQuickPickProduct(product) },
                                        label = {
                                            Text(
                                                text = "${product.name} · ${BillingCalculator.formatTaka(product.unitPrice)}",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Add ${product.name}",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        ),
                                        modifier = Modifier.testTag("quick_pick_${product.id}")
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = draft.productNameInput,
                        onValueChange = onProductNameChange,
                        label = { Text(stringResource(R.string.product_name_label)) },
                        placeholder = { Text("e.g. Shirt, Service Fee, Parcel") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.weight(0.45f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = { onStepProductQty(-1) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("qty_minus_button")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity")
                                }
                                OutlinedTextField(
                                    value = draft.productQtyInput,
                                    onValueChange = onProductQtyChange,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .width(56.dp)
                                        .testTag("product_qty_input"),
                                    label = { Text("Qty", style = MaterialTheme.typography.labelSmall) }
                                )
                                IconButton(
                                    onClick = { onStepProductQty(1) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("qty_plus_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase quantity")
                                }
                            }
                        }

                        OutlinedTextField(
                            value = draft.productPriceInput,
                            onValueChange = onProductPriceChange,
                            label = { Text(stringResource(R.string.product_price_label)) },
                            placeholder = { Text("0") },
                            prefix = { Text("৳ ") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { onAddItem() }),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.55f)
                                .testTag("product_price_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Checkbox(
                                checked = draft.saveToCatalog,
                                onCheckedChange = onToggleSaveToCatalog,
                                modifier = Modifier.testTag("save_to_catalog_checkbox")
                            )
                            Text(
                                text = "Save product for quick pick",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = onAddItem,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("add_item_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddShoppingCart,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (pendingTotal != null) {
                                    "Add (${BillingCalculator.formatTaka(pendingTotal)})"
                                } else {
                                    stringResource(R.string.add_product_button)
                                }
                            )
                        }
                    }

                    AnimatedVisibility(visible = draft.items.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = "Added Items (${draft.items.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            draft.items.forEach { item ->
                                DraftItemRow(
                                    item = item,
                                    onChangeQty = { delta -> onChangeItemQty(item.localId, delta) },
                                    onRemove = { onRemoveItem(item.localId) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "charges_card") {
            // 3. Costing Charge & Advance Tk Card
            Card(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        icon = Icons.Filled.Receipt,
                        title = stringResource(R.string.charges_section_title)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = draft.costingChargeInput,
                            onValueChange = onCostingChargeChange,
                            label = { Text(stringResource(R.string.costing_charge_label)) },
                            placeholder = { Text("0") },
                            prefix = { Text("৳ ") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("costing_charge_input")
                        )

                        OutlinedTextField(
                            value = draft.advanceAmountInput,
                            onValueChange = onAdvanceAmountChange,
                            label = { Text(stringResource(R.string.advance_tk_label)) },
                            placeholder = { Text("0") },
                            prefix = { Text("৳ ") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("advance_tk_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap to mark full payment received:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onFillFullAdvance,
                            enabled = effectiveSummary.totalAmount > 0.0,
                            modifier = Modifier.testTag("full_paid_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Full Paid")
                        }
                    }

                    OutlinedTextField(
                        value = draft.notesInput,
                        onValueChange = onNotesChange,
                        label = { Text(stringResource(R.string.notes_label)) },
                        placeholder = { Text("Delivery time, warranty, or remarks") },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bill_notes_input")
                    )
                }
            }
        }

        item(key = "summary_card") {
            // 4. Live Bill Calculation Summary Card
            BillCalculationSummaryCard(
                summary = effectiveSummary,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }
    }

            // Visible interactive vertical scrollbar along the right edge
            VerticalLazyScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp, horizontal = 3.dp)
            )

            // Quick jump pill when Costing & Advance section is below the fold
            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollDownHint,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            ) {
                Surface(
                    onClick = {
                        coroutineScope.launch {
                            listState.animateScrollToItem(3)
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.testTag("scroll_to_charges_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowDownward,
                            contentDescription = "Scroll down to Costing and Advance",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Costing & Advance",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // Pinned Bottom Submit & Live Total Bar (always visible above NavigationBar)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Total ${BillingCalculator.formatTaka(effectiveSummary.totalAmount)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subLabel = when {
                                effectiveSummary.changeAmount > 0.009 ->
                                    "Change: ${BillingCalculator.formatTaka(effectiveSummary.changeAmount)}"
                                effectiveSummary.dueAmount > 0.009 ->
                                    "Due: ${BillingCalculator.formatTaka(effectiveSummary.dueAmount)}"
                                effectiveSummary.totalAmount > 0.0 -> "Paid in Full"
                                else -> "Add items or costing"
                            }
                            Text(
                                text = subLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (effectiveSummary.dueAmount > 0.009) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onClearBill,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("clear_bill_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.clear_bill),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Button(
                            onClick = onSubmitBill,
                            enabled = !draft.isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("submit_bill_button")
                        ) {
                            if (draft.isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Print,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.submit_bill),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalLazyScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val canScroll by remember {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    if (!canScroll) return

    val coroutineScope = rememberCoroutineScope()
    var trackHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val thumbMetrics by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val totalItems = layoutInfo.totalItemsCount
            if (visibleItems.isEmpty() || totalItems == 0) {
                0.25f to 0f
            } else {
                val avgItemHeight = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
                val estimatedTotal = (avgItemHeight * totalItems +
                    layoutInfo.beforeContentPadding +
                    layoutInfo.afterContentPadding).coerceAtLeast(1f)
                val viewportHeight = layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
                val fraction = (viewportHeight / estimatedTotal).coerceIn(0.20f, 0.78f)
                val progress = when {
                    !listState.canScrollBackward -> 0f
                    !listState.canScrollForward -> 1f
                    else -> {
                        val offset = listState.firstVisibleItemIndex * avgItemHeight +
                            listState.firstVisibleItemScrollOffset
                        val maxOffset = (estimatedTotal - viewportHeight).coerceAtLeast(1f)
                        (offset / maxOffset).coerceIn(0f, 1f)
                    }
                }
                fraction to progress
            }
        }
    }

    val (thumbFraction, scrollProgress) = thumbMetrics
    val minThumbPx = with(density) { 36.dp.toPx() }
    val thumbHeightPx = (trackHeightPx * thumbFraction).coerceAtLeast(minThumbPx)
        .coerceAtMost(trackHeightPx.toFloat().coerceAtLeast(1f))
    val maxThumbOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
    val thumbOffsetPx = (maxThumbOffsetPx * scrollProgress).roundToInt()

    Box(
        modifier = modifier
            .width(14.dp)
            .onSizeChanged { trackHeightPx = it.height }
            .pointerInput(listState) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val layoutInfo = listState.layoutInfo
                    val visibleItems = layoutInfo.visibleItemsInfo
                    val totalItems = layoutInfo.totalItemsCount
                    if (trackHeightPx > 0 && visibleItems.isNotEmpty() && totalItems > 0) {
                        val avgHeight = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
                        val totalContent = (avgHeight * totalItems).coerceAtLeast(1f)
                        val scrollDelta = (dragAmount / trackHeightPx.toFloat()) * totalContent
                        coroutineScope.launch {
                            listState.scrollBy(scrollDelta)
                        }
                    }
                }
            }
            .pointerInput(listState) {
                detectTapGestures { offset ->
                    val layoutInfo = listState.layoutInfo
                    val totalItems = layoutInfo.totalItemsCount
                    if (trackHeightPx > 0 && totalItems > 0) {
                        val targetIndex = ((offset.y / trackHeightPx.toFloat()) * totalItems)
                            .toInt()
                            .coerceIn(0, totalItems - 1)
                        coroutineScope.launch {
                            listState.animateScrollToItem(targetIndex)
                        }
                    }
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        // Subtle track
        Box(
            modifier = Modifier
                .width(5.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        )
        // High-contrast draggable thumb
        if (trackHeightPx > 0) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetPx) }
                    .width(6.dp)
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
            )
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DraftItemRow(
    item: DraftLineItem,
    onChangeQty: (Int) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.productName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.quantity} x ${BillingCalculator.formatTaka(item.unitPrice)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onChangeQty(-1) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = "Decrease ${item.productName} quantity",
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = item.quantity.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                IconButton(
                    onClick = { onChangeQty(1) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Increase ${item.productName} quantity",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Text(
                text = BillingCalculator.formatTaka(item.lineTotal),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            IconButton(
                onClick = onRemove,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Remove ${item.productName}",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun BillCalculationSummaryCard(
    summary: BillingSummary,
    modifier: Modifier = Modifier
) {
    val badgeColor = when (summary.paymentStatus) {
        PaymentStatus.PAID -> MaterialTheme.colorScheme.primaryContainer
        PaymentStatus.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer
        PaymentStatus.DUE -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeTextColor = when (summary.paymentStatus) {
        PaymentStatus.PAID -> MaterialTheme.colorScheme.onPrimaryContainer
        PaymentStatus.PARTIAL -> MaterialTheme.colorScheme.onTertiaryContainer
        PaymentStatus.DUE -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("bill_summary_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bill Calculation",
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    color = badgeColor,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = summary.paymentStatus.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeTextColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            SummaryLine("Products Subtotal", BillingCalculator.formatTaka(summary.subtotal))
            SummaryLine("Costing Charge", BillingCalculator.formatTaka(summary.costingCharge))

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total Bill",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = BillingCalculator.formatTaka(summary.totalAmount),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            SummaryLine("Advance Paid", BillingCalculator.formatTaka(summary.advanceAmount))

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            if (summary.changeAmount > 0.009) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Change Return",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = BillingCalculator.formatTaka(summary.changeAmount),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Due Balance",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (summary.dueAmount > 0.0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = BillingCalculator.formatTaka(summary.dueAmount),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (summary.dueAmount > 0.0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
