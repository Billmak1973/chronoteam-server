// ==========================================
// 1. 全局類型宣告 (讓 TS 認識 Thymeleaf 注入的變量與全局函數)
// ==========================================
//npx esbuild common.ts --bundle --format=iife --global-name=ChronoTeamApp --outfile=../src/main/resources/static/js/common.js
declare global {
    interface Window {
        isLoggedIn: boolean;
        Cart: any;
        Auth: any;
        NotificationSys: any;
        addToCart: (productId: number) => Promise<void>;
        showNotification: (message: string, isError?: boolean) => void;
        updateCartBadge: (count: number) => void;
        formatPrice: (price: number) => string;
        updateCartTotal?: () => void;
        updateSelectedCount?: () => void;
        syncSelectAllCheckbox?: () => void;
    }
}

export {}; // 確保此文件被視為模塊

// ==========================================
// 2. Zustand Stores 定義 (內聯，避免模塊導入報錯)
// ==========================================
import { create } from 'zustand';

interface CartState {
    isOpen: boolean;
    pendingDeleteId: number | null;
    selectedItems: Set<number>;
    // 【補全】後端返回的默認配送值 (如 "ONLINE" 或 "STORE_1")
    defaultDeliveryValue: string;
    setIsOpen: (isOpen: boolean) => void;
    setPendingDeleteId: (id: number | null) => void;
    setDefaultDeliveryValue: (val: string) => void;
    toggleSelection: (cartId: number, isChecked: boolean) => void;
}

export const useCartStore = create<CartState>((set, get) => ({
    isOpen: false,
    pendingDeleteId: null,
    selectedItems: new Set<number>(),
    defaultDeliveryValue: 'ONLINE',
    setIsOpen: (isOpen) => set({ isOpen }),
    setPendingDeleteId: (id) => set({ pendingDeleteId: id }),
    setDefaultDeliveryValue: (val) => set({ defaultDeliveryValue: val }),
    toggleSelection: (cartId, isChecked) => {
        const selectedItems = new Set(get().selectedItems);
        if (isChecked) selectedItems.add(cartId);
        else selectedItems.delete(cartId);
        set({ selectedItems });
    },
}));

interface AuthState {
    isLoginOpen: boolean;
    isRegisterOpen: boolean;
    isLogoutOpen: boolean;
    setLoginOpen: (open: boolean) => void;
    setRegisterOpen: (open: boolean) => void;
    setLogoutOpen: (open: boolean) => void;
}

export const useAuthStore = create<AuthState>((set) => ({
    isLoginOpen: false,
    isRegisterOpen: false,
    isLogoutOpen: false,
    setLoginOpen: (open) => set({ isLoginOpen: open }),
    setRegisterOpen: (open) => set({ isRegisterOpen: open }),
    setLogoutOpen: (open) => set({ isLogoutOpen: open }),
}));

// ==========================================
// 3. 模塊接口定義
// ==========================================

// 【新增】後端返回的配送選項結構
interface DeliveryOption {
    value: string;
    label: string;
    icon?: string;
    storeId?: number | null;
}

// 【新增】後端返回的購物車項結構
interface CartApiItem {
    cartId: number;
    quantity: number;
    price: number;
    selected?: boolean;
    storeName?: string | null;
    product: {
        productId: number;
        description: string;
        image: string;
        stock: number;
    };
}

interface CartModule {
    toggleDropdown: (event?: Event) => void;
    calculateSelectedTotal: () => void;
    loadItems: () => Promise<void>;
    renderItems: (cartItems: CartApiItem[], totalAmount: number, deliveryOptions?: DeliveryOption[]) => void;
    // 【補全】渲染配送下拉選單
    renderDeliveryDropdown: (options: DeliveryOption[] | undefined) => void;
    toggleSelection: (cartId: number, isChecked: boolean) => Promise<void>;
    updateQuantity: (cartId: number, newQuantity: number) => Promise<void>;
    removeFromCart: (productId: number) => void;
    closeDeleteModal: () => void;
    confirmDelete: () => Promise<void>;
    checkout: () => Promise<void>;
}

interface AuthModule {
    openRegisterModal: () => void;
    closeRegisterModal: () => void;
    openLoginModal: () => void;
    closeLoginModal: () => void;
    switchToRegister: () => void;
    switchToLogin: () => void;
    togglePassword: (inputId: string, icon: HTMLElement) => void;
    handleRegister: (e: SubmitEvent) => Promise<void>;
    handleLogin: (e: SubmitEvent) => Promise<void>;
    showLogoutModal: () => void;
    closeLogoutModal: () => void;
    performLogout: () => Promise<void>;
    handleLogout: () => void;
    requireLogin: (url: string, message?: string) => boolean;
    openDeleteAccountModal: () => void;
    closeDeleteAccountModal: () => void;
    confirmDeleteAccount: () => Promise<void>;
}

interface NotificationModule {
    fetchUnreadCounts: () => Promise<void>;
}

// ==========================================
// 4. 全局輔助函數
// ==========================================
window.formatPrice = (price: number): string => {
    return new Intl.NumberFormat('zh-HK', { minimumFractionDigits: 0, maximumFractionDigits: 0 }).format(price);
};

window.showNotification = (message: string, isError: boolean = false): void => {
    const notification = document.createElement('div');
    notification.style.cssText = `
        position: fixed; top: 50%; left: 50%; transform: translate(-50%, -60%);
        background: ${isError ? '#dc3545' : 'var(--gold)'};
        color: ${isError ? 'white' : 'var(--primary)'};
        padding: 1.2rem 2.5rem; border-radius: 12px;
        box-shadow: 0 10px 40px rgba(0,0,0,0.25); z-index: 99999;
        opacity: 0; font-weight: 600; font-size: 1.1rem;
        display: flex; align-items: center; gap: 0.8rem;
        transition: all 0.4s cubic-bezier(0.175, 0.885, 0.32, 1.275);
    `;
    notification.innerHTML = `<span>${message}</span>`;
    document.body.appendChild(notification);
    setTimeout(() => {
        notification.style.opacity = '1';
        notification.style.transform = 'translate(-50%, -50%)';
    }, 10);
    setTimeout(() => {
        notification.style.opacity = '0';
        notification.style.transform = 'translate(-50%, -70%)';
        setTimeout(() => notification.remove(), 400);
    }, 1500);
};

window.updateCartBadge = (count: number): void => {
    const badge = document.getElementById('cartCountBadge');
    if (!badge) return;
    if (count > 0) {
        badge.textContent = count.toString();
        badge.style.display = 'inline-flex';
    } else {
        badge.style.display = 'none';
    }
};

async function addToCart(productId: number) {
    if (typeof window.isLoggedIn === 'undefined' || !window.isLoggedIn) {
        window.showNotification('❌ 請先登入後再加入購物車！', true);
        return;
    }
    try {
        const response = await fetch(`/cart/api/add/${productId}`, { method: 'POST' });
        const data = await response.json();
        if (response.ok) {
            window.showNotification('✅ 已加入購物車');
            Cart.loadItems();
        } else {
            window.showNotification('❌ ' + (data.message || '加入失敗'), true);
        }
    } catch (error) {
        console.error('加入購物車失敗:', error);
        window.showNotification('❌ 網絡錯誤', true);
    }
}
window.addToCart = addToCart;

// ==========================================
// 5. 模塊 1: 購物車模塊
// ==========================================
export const Cart: CartModule = {
    toggleDropdown: (event?: Event) => {
        if (event) event.stopPropagation();
        const dropdown = document.getElementById('cartDropdown');
        if (!dropdown) return;

        const isOpen = !useCartStore.getState().isOpen;
        useCartStore.getState().setIsOpen(isOpen);
        if (isOpen) {
            dropdown.style.display = 'flex';
            dropdown.style.flexDirection = 'column';
            Cart.loadItems();
        } else {
            dropdown.style.display = 'none';
        }
    },

    calculateSelectedTotal: () => {
        const checkboxes = document.querySelectorAll('.cart-item-select:checked');
        let total = 0;
        checkboxes.forEach((checkbox) => {
            const cartItem = checkbox.closest('.cart-item');
            if (cartItem) {
                const priceText = cartItem.querySelector('.cart-item-price')?.textContent?.replace('HK$ ', '').replace(/,/g, '') || '0';
                const quantity = parseInt(cartItem.querySelector('.qty-value')?.textContent || '1', 10);
                total += parseFloat(priceText) * quantity;
            }
        });
        const totalEl = document.getElementById('cartTotalAmount');
        if (totalEl) totalEl.textContent = 'HK$ ' + window.formatPrice(total);
    },

    loadItems: async () => {
        try {
            const response = await fetch('/cart/api/list');
            const data = await response.json();
            if (data.success) {
                // 【補全】保存後端返回的默認配送值
                useCartStore.getState().setDefaultDeliveryValue(data.defaultDeliveryValue || 'ONLINE');
                // 【補全】必須傳遞第三個參數 deliveryOptions
                Cart.renderItems(data.cartItems, data.totalAmount, data.deliveryOptions);
                window.updateCartBadge(data.cartCount);
                useCartStore.getState().selectedItems.clear();
                data.cartItems.forEach((item: CartApiItem) => {
                    if (item.selected !== false) useCartStore.getState().selectedItems.add(item.cartId);
                });
                Cart.calculateSelectedTotal();
                return Promise.resolve();
            }
        } catch (error) {
            console.error('加載購物車失敗:', error);
            return Promise.reject(error);
        }
    },

    renderItems: (cartItems, totalAmount, deliveryOptions) => {
        const container = document.getElementById('cartItemsContainer');

        // 1. 嚴格校驗容器是否存在且位於正確的下拉菜單內
        if (!container) {
            console.error('❌ 找不到 #cartItemsContainer 元素！');
            return;
        }
        if (!container.closest('.cart-dropdown-menu')) {
            console.warn('⚠️ 當前容器不在 .cart-dropdown-menu 內，跳過渲染以防覆蓋詳情頁。');
            return;
        }

        useCartStore.getState().selectedItems.clear();

        // 2. 空狀態處理
        if (!cartItems || cartItems.length === 0) {
            container.innerHTML = `<div class="cart-empty"><i class="fas fa-shopping-basket" style="font-size: 3rem; color: #ddd; margin-bottom: 1rem;"></i><p>購物車是空的</p></div>`;
            const totalEl = document.getElementById('cartTotalAmount');
            if (totalEl) totalEl.textContent = 'HK$ 0';
            return;
        }

        let html = '';
        cartItems.forEach((item: CartApiItem) => {
            const isChecked = item.selected !== false;
            if (isChecked) useCartStore.getState().selectedItems.add(item.cartId);

            // 3. 【補全】直接從 item.storeName 獲取，兼容後端扁平化數據結構
            const storeName = item.storeName ? String(item.storeName).trim() : '';

            // 僅當有店鋪名稱時才渲染 HTML
            const storeHtml = storeName
                ? `<div class="cart-item-store"><i class="fas fa-map-marker-alt"></i> 來自 ${storeName}</div>`
                : '';

            // 4. 拼接商品卡片 HTML
            html += `<div class="cart-item" data-cart-id="${item.cartId}" data-product-id="${item.product.productId}">
            <div class="cart-item-checkbox">
                <input type="checkbox" class="cart-item-select" data-cart-id="${item.cartId}" 
                       onchange="window.Cart.toggleSelection(${item.cartId}, this.checked)" ${isChecked ? 'checked' : ''}>
            </div>
            <div class="cart-item-img">
                <img src="/images/products/${item.product.image}" alt="${item.product.description}" onerror="this.src='/images/placeholder.png'">
            </div>
            <div class="cart-item-info">
                <div class="cart-item-name">${item.product.description}</div>
                <div class="cart-item-price">HK$ ${window.formatPrice(item.price)}</div>
                ${storeHtml}
                <div class="cart-item-quantity">
                    <button class="qty-btn" onclick="window.Cart.updateQuantity(${item.cartId}, ${item.quantity - 1})" ${item.quantity <= 1 ? 'disabled' : ''}>-</button>
                    <span class="qty-value">${item.quantity}</span>
                    <button class="qty-btn" onclick="window.Cart.updateQuantity(${item.cartId}, ${item.quantity + 1})" ${item.quantity >= item.product.stock ? 'disabled' : ''}>+</button>
                </div>
            </div>
            <div class="cart-item-remove" onclick="window.Cart.removeFromCart(${item.product.productId})"><i class="fas fa-trash-alt"></i></div>
        </div>`;
        });

        container.innerHTML = html;
        const totalEl = document.getElementById('cartTotalAmount');
        if (totalEl) totalEl.textContent = 'HK$ ' + window.formatPrice(totalAmount);

        // 【補全】渲染配送下拉選單
        Cart.renderDeliveryDropdown(deliveryOptions);
    },

    // 【補全函數】渲染下拉選單並綁定變更事件 (已整合智能默認值邏輯)
    renderDeliveryDropdown: (options) => {
        // 1. 移除舊的下拉選單（如果存在）
        const oldDropdown = document.getElementById('cart-delivery-dropdown');
        if (oldDropdown) oldDropdown.remove();

        // 2. 如果沒有選項，不渲染
        if (!options || options.length === 0) return;

        // 3. 對比 Cart.defaultDeliveryValue 來決定是否加 selected
        const currentDefault = useCartStore.getState().defaultDeliveryValue || 'ONLINE';

        const optionsHtml = options.map(opt => {
            const isSelected = opt.value === currentDefault ? 'selected' : '';
            return `<option value="${opt.value}" data-store-id="${opt.storeId || ''}" ${isSelected}>${opt.icon || ''} ${opt.label}</option>`;
        }).join('');

        const dropdownHtml = `
            <div id="cart-delivery-dropdown" style="margin-top: 15px; padding: 10px; background: #f8f9fa; border-radius: 8px; border: 1px solid #e9ecef;">
                <label style="font-size: 0.85rem; color: #6c757d; margin-bottom: 5px; display: block; font-weight: 600;">
                    <i class="fas fa-shipping-fast"></i> 選擇配送/取貨方式：
                </label>
                <select id="cart-delivery-select" style="width: 100%; padding: 8px 12px; border: 1px solid #ced4da; border-radius: 6px; font-size: 0.9rem; background: white; cursor: pointer; outline: none;">
                    ${optionsHtml}
                </select>
            </div>
        `;

        // 4. 插入 DOM
        const cartFooter = document.querySelector('.cart-footer');
        if (cartFooter) {
            cartFooter.insertAdjacentHTML('afterbegin', dropdownHtml);
        } else {
            const container = document.getElementById('cartItemsContainer');
            if (container) container.insertAdjacentHTML('beforeend', dropdownHtml);
        }

        // 5. 綁定 change 事件
        const selectEl = document.getElementById('cart-delivery-select');
        if (selectEl) {
            selectEl.addEventListener('change', async function (this: HTMLSelectElement) {
                const selectedOption = this.options[this.selectedIndex];
                const storeId = selectedOption.getAttribute('data-store-id');

                // 構建請求參數：網購(ONLINE) storeId 為空；門店傳遞具體 ID
                const params = new URLSearchParams();
                if (storeId && storeId !== '') params.append('storeId', storeId);

                try {
                    // 調用後端 API 批量更新 selected 狀態（後端只負責「取消選中不符合條件的商品」）
                    const response = await fetch(`/cart/api/update-selection-by-delivery?${params.toString()}`, { method: 'PUT' });
                    if (response.ok) {
                        // 重新加載購物車數據並渲染，反映後端取消選中後的最新狀態
                        await Cart.loadItems();
                        window.showNotification(`✅ 已切換為「${selectedOption.text.trim()}」模式 (不符商品已取消選中)`);
                    } else {
                        window.showNotification('❌ 切換配送方式失敗', true);
                    }
                } catch (error) {
                    console.error('更新購物車選中狀態錯誤:', error);
                    window.showNotification('❌ 網絡錯誤', true);
                }
            });
        }
    },

    toggleSelection: async (cartId: number, isChecked: boolean) => {
        useCartStore.getState().toggleSelection(cartId, isChecked);
        try {
            await fetch(`/cart/api/toggle-selection/${cartId}?isSelected=${isChecked}`, { method: 'PUT' });
            if (window.location.pathname === '/cart/view') {
                const detailCheckbox = document.querySelector(`.cart-items-list input[data-cart-id="${cartId}"]`) as HTMLInputElement;
                if (detailCheckbox) {
                    detailCheckbox.checked = isChecked;
                    const cartItem = detailCheckbox.closest('.cart-item');
                    if (isChecked) cartItem?.classList.remove('not-selected');
                    else cartItem?.classList.add('not-selected');
                    if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
                    if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
                    if (typeof window.syncSelectAllCheckbox === 'function') window.syncSelectAllCheckbox();
                }
            }
        } catch (error) {
            console.error('同步選中狀態失敗:', error);
            useCartStore.getState().toggleSelection(cartId, !isChecked);
            if (window.location.pathname === '/cart/view') {
                const detailCheckbox = document.querySelector(`.cart-items-list input[data-cart-id="${cartId}"]`) as HTMLInputElement;
                if (detailCheckbox) {
                    detailCheckbox.checked = !isChecked;
                    const cartItem = detailCheckbox.closest('.cart-item');
                    if (isChecked) cartItem?.classList.add('not-selected');
                    else cartItem?.classList.remove('not-selected');
                    if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
                    if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
                    if (typeof window.syncSelectAllCheckbox === 'function') window.syncSelectAllCheckbox();
                }
            }
            window.showNotification('❌ 網絡錯誤，同步失敗', true);
            return;
        }
        Cart.calculateSelectedTotal();
    },

    updateQuantity: async (cartId: number, newQuantity: number) => {
        if (newQuantity <= 0) return;

        const navQtyElement = document.querySelector(`#cartItemsContainer [data-cart-id="${cartId}"] .qty-value`) as HTMLElement;
        const originalNavQty = navQtyElement ? parseInt(navQtyElement.textContent || '1', 10) : newQuantity;

        const detailQtyElement = document.querySelector(`.cart-items-list [data-cart-id="${cartId}"] .qty-value`) as HTMLElement;
        const originalDetailQty = detailQtyElement ? parseInt(detailQtyElement.textContent || '1', 10) : newQuantity;

        if (navQtyElement) navQtyElement.textContent = newQuantity.toString();
        if (detailQtyElement) detailQtyElement.textContent = newQuantity.toString();

        if (detailQtyElement) {
            const detailCartItem = detailQtyElement.closest('.cart-item') as HTMLElement | null;
            const price = parseFloat(detailCartItem?.dataset.price || '0');
            const subtotalSpan = detailCartItem?.querySelector('.item-subtotal span');
            if (subtotalSpan) subtotalSpan.textContent = (price * newQuantity).toLocaleString('zh-HK');
            if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
            if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
        }

        try {
            const response = await fetch(`/cart/api/update/${cartId}?quantity=${newQuantity}`, { method: 'PUT' });
            const data = await response.json();

            if (response.ok) {
                await Cart.loadItems();
                window.showNotification('✅ 數量更新成功');
            } else {
                // 回滾 UI
                if (navQtyElement) navQtyElement.textContent = originalNavQty.toString();
                if (detailQtyElement) detailQtyElement.textContent = originalDetailQty.toString();
                if (detailQtyElement) {
                    const detailCartItem = detailQtyElement.closest('.cart-item') as HTMLElement | null;
                    const price = parseFloat(detailCartItem?.dataset.price || '0');
                    const subtotalSpan = detailCartItem?.querySelector('.item-subtotal span');
                    if (subtotalSpan) subtotalSpan.textContent = (price * originalDetailQty).toLocaleString('zh-HK');
                    if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
                    if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
                }
                window.showNotification('❌ ' + (data.message || '更新失敗'), true);
            }
        } catch (error) {
            console.error('更新購物車失敗:', error);
            if (navQtyElement) navQtyElement.textContent = originalNavQty.toString();
            if (detailQtyElement) detailQtyElement.textContent = originalDetailQty.toString();
            if (detailQtyElement) {
                const detailCartItem = detailQtyElement.closest('.cart-item') as HTMLElement | null;
                const price = parseFloat(detailCartItem?.dataset.price || '0');
                const subtotalSpan = detailCartItem?.querySelector('.item-subtotal span');
                if (subtotalSpan) subtotalSpan.textContent = (price * originalDetailQty).toLocaleString('zh-HK');
                if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
                if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
            }
            window.showNotification('❌ 網絡錯誤，同步失敗', true);
        }
    },

    removeFromCart: (productId: number) => {
        useCartStore.getState().setPendingDeleteId(productId);
        const modal = document.getElementById('cartDeleteModal');
        if (modal) {
            modal.style.display = 'flex';
            document.body.style.overflow = 'hidden';
        }
    },

    closeDeleteModal: () => {
        const modal = document.getElementById('cartDeleteModal');
        if (modal) {
            modal.style.display = 'none';
            document.body.style.overflow = '';
        }
        useCartStore.getState().setPendingDeleteId(null);
    },

    confirmDelete: async () => {
        const pendingDeleteId = useCartStore.getState().pendingDeleteId;
        if (!pendingDeleteId) return;

        const detailCartItem = document.querySelector(`.cart-items-list [data-product-id="${pendingDeleteId}"]`);

        try {
            const response = await fetch(`/cart/api/remove/${pendingDeleteId}`, { method: 'DELETE' });
            if (response.ok) {
                Cart.closeDeleteModal();
                window.showNotification('✅ 商品已移除');
                await Cart.loadItems();

                if (window.location.pathname === '/cart/view' && detailCartItem) {
                    (detailCartItem as HTMLElement).style.transition = 'all 0.3s ease';
                    (detailCartItem as HTMLElement).style.opacity = '0';
                    (detailCartItem as HTMLElement).style.transform = 'translateX(-20px)';
                    setTimeout(() => {
                        detailCartItem?.remove();
                        const remainingItems = document.querySelectorAll('.cart-items-list .cart-item');
                        if (remainingItems.length === 0) {
                            location.reload();
                        } else {
                            if (typeof window.updateCartTotal === 'function') window.updateCartTotal();
                            if (typeof window.updateSelectedCount === 'function') window.updateSelectedCount();
                            if (typeof window.syncSelectAllCheckbox === 'function') window.syncSelectAllCheckbox();
                        }
                    }, 300);
                }
            } else {
                const data = await response.json();
                window.showNotification('❌ ' + (data.message || '移除失敗'), true);
            }
        } catch (error) {
            console.error('移除商品失敗:', error);
            window.showNotification('❌ 網絡錯誤，同步失敗', true);
            Cart.closeDeleteModal();
        }
    },

    checkout: async () => {
        if (!window.isLoggedIn) {
            window.showNotification('❌ 請先登入！', true);
            return;
        }
        if (useCartStore.getState().selectedItems.size === 0) {
            window.showNotification('❌ 請至少選擇一件商品！', true);
            return;
        }
        const btn = document.querySelector('.checkout-btn');
        const originalText = btn?.innerHTML || '';
        try {
            const response = await fetch('/checkout/api/create', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ selectedCartIds: Array.from(useCartStore.getState().selectedItems) }),
            });
            const result = await response.json();
            if (response.ok && result.success) {
                window.location.href = `/checkout?orderNo=${result.data}`;
            } else {
                window.showNotification('❌ ' + (result.message || '創建訂單失敗'), true);
                if (btn) btn.innerHTML = originalText;
            }
        } catch (error) {
            console.error('結賬錯誤:', error);
            window.showNotification('❌ 網絡錯誤', true);
            if (btn) btn.innerHTML = originalText;
        }
    }
};
window.Cart = Cart;

// ==========================================
// 6. 模塊 2: 認證與權限模塊
// ==========================================
export const Auth: AuthModule = {
    openRegisterModal: () => {
        useAuthStore.getState().setRegisterOpen(true);
        const modal = document.getElementById('registerModal');
        if (modal) {
            modal.style.display = 'flex';
            document.body.style.overflow = 'hidden';
            const msg = document.getElementById('registerMsg');
            if (msg) msg.textContent = '';
            const form = document.getElementById('registerForm') as HTMLFormElement;
            if (form) form.reset();
        }
    },
    closeRegisterModal: () => {
        useAuthStore.getState().setRegisterOpen(false);
        const modal = document.getElementById('registerModal');
        if (modal) {
            modal.style.display = 'none';
            document.body.style.overflow = '';
        }
    },
    openLoginModal: () => {
        useAuthStore.getState().setLoginOpen(true);
        const modal = document.getElementById('loginModal');
        if (modal) {
            modal.style.display = 'flex';
            document.body.style.overflow = 'hidden';
            const msg = document.getElementById('loginMsg');
            if (msg) msg.textContent = '';
            const form = document.getElementById('loginForm') as HTMLFormElement;
            if (form) form.reset();
        }
    },
    closeLoginModal: () => {
        useAuthStore.getState().setLoginOpen(false);
        const modal = document.getElementById('loginModal');
        if (modal) {
            modal.style.display = 'none';
            document.body.style.overflow = '';
        }
    },
    switchToRegister: () => {
        Auth.closeLoginModal();
        setTimeout(Auth.openRegisterModal, 200);
    },
    switchToLogin: () => {
        Auth.closeRegisterModal();
        setTimeout(Auth.openLoginModal, 200);
    },
    togglePassword: (inputId: string, icon: HTMLElement) => {
        const input = document.getElementById(inputId) as HTMLInputElement;
        if (!input) return;
        if (input.type === 'password') {
            input.type = 'text';
            icon.classList.replace('fa-eye', 'fa-eye-slash');
        } else {
            input.type = 'password';
            icon.classList.replace('fa-eye-slash', 'fa-eye');
        }
    },
    handleRegister: async (e: SubmitEvent) => {
        e.preventDefault();
        const form = e.target as HTMLFormElement;
        const msg = document.getElementById('registerMsg');
        if (!msg) return;

        // 1. 密碼一致性校驗
        if ((form.elements.namedItem('password') as HTMLInputElement).value !== (form.elements.namedItem('confirmPassword') as HTMLInputElement).value) {
            msg.textContent = '❌ 兩次密碼輸入不一致';
            msg.style.color = 'var(--accent)';
            (form.elements.namedItem('confirmPassword') as HTMLInputElement).focus();
            return;
        }

        // 2. 獲取地址輸入框 (使用 ID 獲取更穩妥)
        const addressInput = document.getElementById('regAddress') as HTMLInputElement;
        // 【核心】級聯選擇器已經自動將「區域 + 行政區」寫入 regAddress，直接取值即可
        const fullAddress = addressInput ? addressInput.value.trim() : '';

        // 3. 簡單校驗：如果填寫了地址，確保它不為空
        if (fullAddress && fullAddress.length < 3) {
            msg.textContent = '❌ 詳細地址不能為空！';
            msg.style.color = 'var(--accent)';
            if (addressInput) {
                addressInput.focus();
                addressInput.style.borderColor = '#e94560';
            }
            return;
        }

        msg.textContent = '';
        try {
            // 4. 構建發送至後端的數據 (後端 UserService 會直接使用 fullAddress)
            const formData = {
                username: (form.elements.namedItem('username') as HTMLInputElement).value.trim(),
                name: (form.elements.namedItem('name') as HTMLInputElement).value.trim(),
                email: (form.elements.namedItem('email') as HTMLInputElement).value.trim(),
                password: (form.elements.namedItem('password') as HTMLInputElement).value,
                phone: (form.elements.namedItem('phone') as HTMLInputElement).value.trim(),
                fullAddress: fullAddress
            };
            const response = await fetch('/api/register', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(formData),
            });
            const result = await response.json();
            if (response.ok) {
                msg.textContent = '✅ 註冊成功！3秒後自動登入...';
                msg.style.color = 'green';
                setTimeout(() => {
                    Auth.closeRegisterModal();
                    Auth.openLoginModal();
                    const loginForm = document.getElementById('loginForm') as HTMLFormElement;
                    if (loginForm) {
                        (loginForm.elements.namedItem('username') as HTMLInputElement).value = formData.username;
                        (loginForm.elements.namedItem('password') as HTMLInputElement).focus();
                    }
                }, 2500);
            } else {
                msg.textContent = '❌ ' + (result.message || '註冊失敗，請重試');
                msg.style.color = 'var(--accent)';
            }
        } catch (error) {
            msg.textContent = '❌ 網絡錯誤，請檢查連接';
            msg.style.color = 'var(--accent)';
            console.error('註冊錯誤:', error);
        }
    },
    handleLogin: async (e: SubmitEvent) => {
        e.preventDefault();
        const form = e.target as HTMLFormElement;
        const msg = document.getElementById('loginMsg');
        if (!msg) return;
        msg.textContent = '';
        msg.style.color = 'var(--accent)';

        try {
            const response = await fetch('/api/login', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    username: (form.elements.namedItem('username') as HTMLInputElement).value.trim(),
                    password: (form.elements.namedItem('password') as HTMLInputElement).value,
                }),
            });
            const result = await response.json();
            if (response.ok) {
                msg.textContent = '✅ 登入成功！正在刷新...';
                msg.style.color = 'green';
                setTimeout(() => {
                    Auth.closeLoginModal();
                    window.location.reload();
                }, 1200);
            } else {
                let errorMsg = result.message || '用戶名或密碼錯誤';
                if (errorMsg.startsWith('USER_NOT_FOUND:')) {
                    errorMsg = '❌ 該用戶名不存在';
                    const input = form.querySelector('input[name="username"]') as HTMLElement;
                    input.classList.add('shake');
                    setTimeout(() => input.classList.remove('shake'), 500);
                } else if (errorMsg.startsWith('INVALID_PASSWORD:')) {
                    errorMsg = '❌ 輸入密碼不正確';
                    const input = form.querySelector('input[name="password"]') as HTMLElement;
                    input.classList.add('shake');
                    setTimeout(() => input.classList.remove('shake'), 500);
                } else {
                    errorMsg = '❌ ' + errorMsg;
                }
                msg.textContent = errorMsg;
            }
        } catch (error) {
            msg.textContent = '❌ 網絡錯誤，請檢查連接';
        }
    },
    showLogoutModal: () => {
        useAuthStore.getState().setLogoutOpen(true);
        const modal = document.getElementById('logoutModal');
        if (modal) {
            modal.style.display = 'flex';
            document.body.style.overflow = 'hidden';
        }
    },
    closeLogoutModal: () => {
        useAuthStore.getState().setLogoutOpen(false);
        const modal = document.getElementById('logoutModal');
        if (modal) {
            modal.style.display = 'none';
            document.body.style.overflow = '';
        }
    },
    performLogout: async () => {
        Auth.closeLogoutModal();
        try {
            await fetch('/logout', { method: 'POST', headers: { 'Content-Type': 'application/json' } });
            window.location.href = '/';
        } catch (error) {
            console.error('登出失敗:', error);
            window.location.href = '/';
        }
    },
    handleLogout: () => {
        Auth.showLogoutModal();
    },
    requireLogin: (url: string, message?: string) => {
        if (typeof window.isLoggedIn === 'undefined' || !window.isLoggedIn) {
            window.showNotification(message || '❌ 請先登入！', true);
            setTimeout(() => { Auth.openLoginModal(); }, 500);
            return false;
        }
        window.location.href = url;
        return true;
    },

    openDeleteAccountModal: () => {
        const modal = document.getElementById('deleteAccountModal');
        if (modal) {
            modal.style.display = 'flex';
            document.body.style.overflow = 'hidden';
            const reasonInput = document.getElementById('deleteAccountReasonInput') as HTMLTextAreaElement;
            if (reasonInput) reasonInput.value = ''; // 清空上次輸入
        }
    },

    closeDeleteAccountModal: () => {
        const modal = document.getElementById('deleteAccountModal');
        if (modal) {
            modal.style.display = 'none';
            document.body.style.overflow = '';
        }
    },

    confirmDeleteAccount: async () => {
        const reasonInput = document.getElementById('deleteAccountReasonInput') as HTMLTextAreaElement;
        const reason = reasonInput ? reasonInput.value.trim() : '';

        // 必填校驗
        if (!reason) {
            window.showNotification('❌ 註銷賬戶必須填寫原因！', true);
            reasonInput?.focus();
            return;
        }

        try {
            const response = await fetch('/api/account/deactivate', {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    isDeactivated: true,
                    deactivationReason: reason
                })
            });

            const result = await response.json();
            if (response.ok && result.success) {
                window.showNotification('✅ 賬號已成功註銷，感謝您曾使用 ChronoTeam！');
                Auth.closeDeleteAccountModal();

                // 註銷成功後，延遲 1.5 秒強制登出並跳轉首頁
                setTimeout(async () => {
                    await fetch('/logout', { method: 'POST' });
                    window.location.href = '/';
                }, 1500);
            } else {
                window.showNotification('❌ ' + (result.message || '註銷失敗，請稍後重試'), true);
            }
        } catch (error) {
            console.error('註銷賬戶錯誤:', error);
            window.showNotification('❌ 網絡錯誤，請稍後重試', true);
        }
    }
};
window.Auth = Auth;

// ==========================================
// 7. 模塊 3: 通知系統模塊
// ==========================================
export const NotificationSys: NotificationModule = {
    fetchUnreadCounts: async () => {
        try {
            const response = await fetch('/api/notifications/unread-count');
            const data: any = await response.json();

            // 1. 更新消息通知紅點
            const msgBadge = document.getElementById('notificationBadge');
            if (msgBadge) {
                if (data.messageCount > 0) {
                    msgBadge.textContent = data.messageCount > 99 ? '99+' : data.messageCount.toString();
                    msgBadge.style.display = 'inline-flex';
                } else {
                    msgBadge.style.display = 'none';
                }
            }

            // 2. 更新系統通知紅點
            const sysBadge = document.getElementById('systemNotificationBadge');
            if (sysBadge) {
                if (data.systemCount > 0) {
                    sysBadge.textContent = data.systemCount > 99 ? '99+' : data.systemCount.toString();
                    sysBadge.style.display = 'inline-flex';
                } else {
                    sysBadge.style.display = 'none';
                }
            }

            // ==========================================
            // 【核心功能】：智能跳轉邏輯 (優先級規則：回復 > @提及 > 點贊)
            // ==========================================
            let targetTab = 'MY';
            if (data.replyCount > 0) targetTab = 'REPLY';
            else if (data.mentionCount > 0) targetTab = 'MENTION';
            else if (data.likeCount > 0) targetTab = 'LIKED_ME';

            const navLinks = document.querySelectorAll('a[href^="/account/reviews"]');
            navLinks.forEach(link => {
                if (data.messageCount > 0) {
                    (link as HTMLAnchorElement).href = `/account/reviews?type=${targetTab}`;
                } else {
                    (link as HTMLAnchorElement).href = `/account/reviews`;
                }
            });
        } catch (error) {
            console.error('獲取通知失敗:', error);
        }
    }
};
window.NotificationSys = NotificationSys;

// ==========================================
// 8. 模塊 4: 註冊表單 - 區域級聯選擇與自動填充
// ==========================================
const RegionCascade = {
    init: () => {
        const regionSelect = document.getElementById('regionSelect') as HTMLSelectElement;
        const districtSelect = document.getElementById('districtSelect') as HTMLSelectElement;
        const addressInput = document.getElementById('regAddress') as HTMLInputElement;

        // 核心修復：安全護欄！common.js 全局加載，非註冊彈窗頁面這些元素是 null
        if (!regionSelect || !districtSelect || !addressInput) return;

        const districtData: Record<string, string[]> = {
            港岛: ['中西区', '湾仔区', '东区', '南区'],
            九龙: ['油尖旺区', '深水埗区', '九龙城区', '黄大仙区', '观塘区'],
            新界: ['荃湾区', '屯门区', '元朗区', '北区', '大埔区', '西贡区', '沙田区', '葵青区', '离岛区'],
        };

        // 1. 監聽第一級下拉框變化
        regionSelect.addEventListener('change', function () {
            const selectedRegion = this.value;
            districtSelect.innerHTML = '<option value="">请选择行政区</option>';
            districtSelect.disabled = true;
            districtSelect.style.backgroundColor = '#f8f9fa';
            if (selectedRegion && districtData[selectedRegion]) {
                districtSelect.disabled = false;
                districtSelect.style.backgroundColor = 'white';
                districtData[selectedRegion].forEach((district) => {
                    const option = document.createElement('option');
                    option.value = district;
                    option.textContent = district;
                    districtSelect.appendChild(option);
                });
            }
        });

        // 2. 監聽第二級下拉框變化 -> 自動填入地址欄
        districtSelect.addEventListener('change', function () {
            const region = regionSelect.value;
            const district = this.value;
            if (region && district) {
                if (!addressInput.value.startsWith(region)) {
                    addressInput.value = region + ' ' + district + ' ';
                } else {
                    if (addressInput.value.trim() === '') {
                        addressInput.value = region + ' ' + district + ' ';
                    }
                }
                addressInput.focus();
                addressInput.classList.remove('is-invalid');
            }
        });

        // 核心修復：必須指定 registerForm，避免抓到頁面第一個表單（通常是登入表單）
        const registerForm = document.getElementById('registerForm');
        if (registerForm) {
            registerForm.addEventListener('submit', function (e: Event) {
                const region = regionSelect.value;
                const address = addressInput.value.trim();
                if (region && (!address || !address.includes(region))) {
                    e.preventDefault();
                    window.showNotification('❌ 既然選擇了區域，詳細地址不能為空，且必須包含所選區域！', true);
                    addressInput.focus();
                    addressInput.style.borderColor = '#e94560';
                }
            });
        }
    }
};

// ==========================================
// 9. 模塊 5: 滾動通知功能 (已整合 LTR 反轉 + 動態速度計算 + 間隔設置)
// ==========================================
async function loadScrollingNotification() {
    try {
        const response = await fetch('/api/config/notification');
        const config: any = await response.json();
        const container = document.getElementById('notificationContainer');
        const notificationText = document.getElementById('scrollingNotification');

        if (!container || !notificationText) return;
        if (!config.notificationText || config.notificationText.trim() === '') {
            container.style.display = 'none';
            return;
        }

        // 【核心】根據方向重建 DOM 節點，實現 LTR 模式下的字符反轉
        const text = config.notificationText;
        const scrollEnabled = config.scrollEnabled !== 'false';
        const direction = config.scrollDirection || 'rtl';

        notificationText.innerHTML = '';
        notificationText.style.whiteSpace = 'nowrap';

        if (scrollEnabled && direction === 'ltr') {
            // LTR：將文字拆分為字符數組並反轉，配合動畫視覺上首字最先從左邊出來
            const chars = text.split('').reverse();
            for (const char of chars) {
                const span = document.createElement('span');
                span.textContent = char;
                notificationText.appendChild(span);
            }
        } else {
            // RTL 方向或固定顯示模式均保持原始文字順序
            for (const char of text) {
                const span = document.createElement('span');
                span.textContent = char;
                notificationText.appendChild(span);
            }
        }

        notificationText.style.color = config.textColor || '#FFFFFF';
        notificationText.style.fontWeight = config.fontWeight || 'normal';
        notificationText.style.fontSize = (config.fontSize || '14') + 'px';
        notificationText.style.fontStyle = (config.fontItalic === 'true') ? 'italic' : 'normal';

        if (scrollEnabled) {
            notificationText.classList.remove('is-scrolling-rtl', 'is-scrolling-ltr');
            const speed = config.scrollSpeed || 'normal';
            const intervalSeconds = parseFloat(config.scrollInterval) || 0;

            let secondsPerChar = 1.4; // 默認 (中速)
            if (speed === 'slow') secondsPerChar = 1.7;
            else if (speed === 'fast') secondsPerChar = 1.2;

            // 總週期時間 = 純滾動時間 + 用戶設置的靜止間隔時間
            const totalChars = text.length;
            const pureScrollDuration = totalChars * secondsPerChar;
            const totalCycleDuration = pureScrollDuration + intervalSeconds;
            const finalDuration = Math.max(5, totalCycleDuration);

            if (direction === 'ltr') {
                notificationText.classList.add('is-scrolling-ltr');
                notificationText.style.animationDuration = `${finalDuration}s`;
            } else {
                notificationText.classList.add('is-scrolling-rtl');
                notificationText.style.animationDuration = `${finalDuration}s`;
            }
        } else {
            // 固定模式：移除所有滚动类名
            notificationText.classList.remove('is-scrolling-rtl', 'is-scrolling-ltr');
            notificationText.style.animation = 'none';
        }
        container.style.display = 'flex';
    } catch (error) {
        console.error('加載滾動通知失敗:', error);
    }
}

// ==========================================
// 10. 全域事件綁定與初始化
// ==========================================
document.addEventListener('DOMContentLoaded', () => {
    RegionCascade.init();
    loadScrollingNotification();

    const loginModal = document.getElementById('loginModal');
    if (loginModal) {
        loginModal.addEventListener('click', (e) => {
            if (e.target === loginModal) Auth.closeLoginModal();
        });
    }

    const registerModal = document.getElementById('registerModal');
    if (registerModal) {
        registerModal.addEventListener('click', (e) => {
            if (e.target === registerModal) Auth.closeRegisterModal();
        });
    }

    // 購物車初始化 (在 Auth 模塊加載後執行更安全)
    if (document.querySelector('.nav-dropdown') && typeof Cart !== 'undefined') {
        Cart.loadItems();
    }

    // 購物車外部點擊關閉
    document.addEventListener('click', (e) => {
        const cartDropdown = document.getElementById('cartDropdown');
        if (cartDropdown && !cartDropdown.contains(e.target as Node)) {
            cartDropdown.style.display = 'none';
            useCartStore.getState().setIsOpen(false);
        }
    });

    // 購物車 hover 容器 mouseleave 關閉
    const cartDropdownEl = document.getElementById('cartDropdown');
    const cartNavContainer = cartDropdownEl ? cartDropdownEl.closest('.nav-dropdown') : null;
    if (cartNavContainer) {
        cartNavContainer.addEventListener('mouseleave', () => {
            const dropdown = document.getElementById('cartDropdown');
            if (dropdown) {
                dropdown.style.display = '';
                dropdown.style.flexDirection = '';
                useCartStore.getState().setIsOpen(false);
            }
        });
    }

    // 點擊刪除彈窗遮罩層關閉
    const cartDeleteModal = document.getElementById('cartDeleteModal');
    if (cartDeleteModal) {
        cartDeleteModal.addEventListener('click', (e) => {
            if (e.target === cartDeleteModal) Cart.closeDeleteModal();
        });
    }

    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') {
            const modal = document.getElementById('cartDeleteModal');
            if (modal && modal.style.display === 'flex') Cart.closeDeleteModal();
            Auth.closeRegisterModal();
            Auth.closeLoginModal();
            Auth.closeLogoutModal();
            Auth.closeDeleteAccountModal();
        }
    });

    // 點擊遮罩層關閉登出彈窗
    document.addEventListener('click', (e) => {
        const logoutModal = document.getElementById('logoutModal');
        if (logoutModal && e.target === logoutModal) {
            Auth.closeLogoutModal();
        }
        const deleteAccountModal = document.getElementById('deleteAccountModal');
        if (deleteAccountModal && e.target === deleteAccountModal) {
            Auth.closeDeleteAccountModal();
        }
    });

    // 僅在用戶已登入時獲取通知
    if (typeof window.isLoggedIn !== 'undefined' && window.isLoggedIn) {
        NotificationSys.fetchUnreadCounts();
    }
});