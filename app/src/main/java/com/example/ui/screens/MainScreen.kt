package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.auth.signOut
import com.example.model.ShopSettings
import com.example.viewmodel.BillingViewModel

const val ROUTE_BILLING = "billing"
const val ROUTE_CATALOG = "catalog"
const val ROUTE_PRINTER = "printer"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val destinations = listOf(
    NavDestination(
        route = ROUTE_BILLING,
        labelRes = R.string.nav_new_bill,
        selectedIcon = Icons.Filled.AddBox,
        unselectedIcon = Icons.Outlined.AddBox,
        testTag = "nav_tab_billing"
    ),
    NavDestination(
        route = ROUTE_CATALOG,
        labelRes = R.string.nav_catalog,
        selectedIcon = Icons.Filled.Inventory2,
        unselectedIcon = Icons.Outlined.Inventory2,
        testTag = "nav_tab_catalog"
    ),
    NavDestination(
        route = ROUTE_PRINTER,
        labelRes = R.string.nav_printer,
        selectedIcon = Icons.Filled.Print,
        unselectedIcon = Icons.Outlined.Print,
        testTag = "nav_tab_printer"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: BillingViewModel,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_BILLING

    val draftBill by viewModel.draftBill.collectAsStateWithLifecycle()
    val liveSummary by viewModel.liveBillingSummary.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val shopSettings by viewModel.shopSettingsState.collectAsStateWithLifecycle()
    val previewData by viewModel.previewData.collectAsStateWithLifecycle()
    val pairedPrinters by viewModel.pairedPrinters.collectAsStateWithLifecycle()
    val isPrinting by viewModel.isPrinting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val activePrinterName = shopSettings?.defaultPrinterName.orEmpty()
    val topTitle = draftBill.companyName.ifBlank {
        shopSettings?.shopName?.takeIf { it.isNotBlank() && it != "My Shop" && it != "BillPrint POS" }
            ?: stringResource(R.string.app_name)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = topTitle,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (activePrinterName.isNotBlank()) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clickable { navigateToTab(ROUTE_PRINTER) }
                                .testTag("top_printer_status_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (activePrinterName.isNotBlank()) {
                                        Icons.Filled.BluetoothConnected
                                    } else {
                                        Icons.Filled.Bluetooth
                                    },
                                    contentDescription = "BM58E Printer Status",
                                    tint = if (activePrinterName.isNotBlank()) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = activePrinterName.ifBlank { "BM58E Setup" },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (activePrinterName.isNotBlank()) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.size(12.dp))
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_BILLING,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(ROUTE_BILLING) {
                            NewBillScreen(
                                draft = draftBill,
                                summary = liveSummary,
                                productsState = productsState,
                                onStartEditingCompany = viewModel::startEditingCompany,
                                onSaveCompanyInfo = viewModel::saveFixedCompanyInfo,
                                onCompanyNameChange = viewModel::updateCompanyName,
                                onCompanyPhoneChange = viewModel::updateCompanyPhone,
                                onCompanyAddressChange = viewModel::updateCompanyAddress,
                                onCustomerNameChange = viewModel::updateCustomerName,
                                onCustomerPhoneChange = viewModel::updateCustomerPhone,
                                onProductNameChange = viewModel::updateProductNameInput,
                                onProductQtyChange = viewModel::updateProductQtyInput,
                                onStepProductQty = viewModel::stepProductQty,
                                onProductPriceChange = viewModel::updateProductPriceInput,
                                onToggleSaveToCatalog = viewModel::toggleSaveToCatalog,
                                onAddItem = viewModel::addDraftItem,
                                onQuickPickProduct = viewModel::addCatalogProductToBill,
                                onChangeItemQty = viewModel::changeDraftItemQuantity,
                                onRemoveItem = viewModel::removeDraftItem,
                                onCostingChargeChange = viewModel::updateCostingChargeInput,
                                onAdvanceAmountChange = viewModel::updateAdvanceAmountInput,
                                onFillFullAdvance = viewModel::fillFullAdvance,
                                onNotesChange = viewModel::updateNotesInput,
                                onClearBill = viewModel::clearDraftBill,
                                onSubmitBill = { viewModel.submitAndShowInvoice(context) }
                            )
                        }

                        composable(ROUTE_CATALOG) {
                            CatalogScreen(
                                productsState = productsState,
                                onSaveProduct = viewModel::saveProduct,
                                onDeleteProduct = viewModel::deleteProduct,
                                onAddToBill = { product ->
                                    viewModel.addCatalogProductToBill(product)
                                    navigateToTab(ROUTE_BILLING)
                                }
                            )
                        }

                        composable(ROUTE_PRINTER) {
                            PrinterSettingsScreen(
                                shopSettings = shopSettings,
                                pairedPrinters = pairedPrinters,
                                isPrinting = isPrinting,
                                userEmail = userEmail,
                                onRefreshPrinters = { viewModel.refreshPairedPrinters(context) },
                                onSelectPrinter = viewModel::selectDefaultPrinter,
                                onTestPrint = { addr, name ->
                                    viewModel.testPrintBm58e(context, addr, name)
                                },
                                onSaveShopSettings = { name, phone, addr, footer ->
                                    viewModel.saveShopSettings(name, phone, addr, footer)
                                },
                                onSignOut = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val currentPreview = previewData
    if (currentPreview != null) {
        InvoicePreviewSheet(
            invoice = currentPreview.invoice,
            shopSettings = currentPreview.company,
            isPrinting = isPrinting,
            onDismiss = viewModel::closeInvoicePreview,
            onPrintBm58e = {
                viewModel.printInvoiceToBm58e(
                    context = context,
                    invoice = currentPreview.invoice,
                    company = currentPreview.company
                )
            },
            onGoToPrinterSettings = {
                viewModel.closeInvoicePreview()
                navigateToTab(ROUTE_PRINTER)
            },
            onUpdatePayment = { adv, cost ->
                viewModel.updateInvoicePayment(currentPreview.invoice, adv, cost)
            },
            onDelete = { viewModel.deleteInvoice(currentPreview.invoice.id) }
        )
    }
}
