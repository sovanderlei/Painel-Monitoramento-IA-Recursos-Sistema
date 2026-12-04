package com.portfolio.agent.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class OrderTools {

    @Tool(description = "Consulta o status atual de um pedido pelo código")
    public String checkOrderStatus(@ToolParam(description = "Código do pedido, ex: PED-101") String orderId) {
        Map<String, String> db = Map.of(
            "PED-101", "EM_TRANSPORTE - Previsão de entrega hoje às 18h",
            "PED-102", "AGUARDANDO_PAGAMENTO",
            "PED-103", "CANCELADO_POR_ESTOQUE"
        );
        return db.getOrDefault(orderId.toUpperCase(), "PEDIDO_NAO_ENCONTRADO");
    }

    @Tool(description = "Lista os códigos dos pedidos de um cliente. Use antes de consultar os pedidos quando o usuário informar apenas o cliente.")
    public String listCustomerOrders(@ToolParam(description = "Código do cliente, ex: CLI-01") String customerId) {
        Map<String, String> clientes = Map.of(
            "CLI-01", "PED-101, PED-102, PED-103",
            "CLI-02", "PED-102",
            "CLI-03", "PED-103"
        );
        return clientes.getOrDefault(customerId.toUpperCase(), "CLIENTE_NAO_ENCONTRADO");
    }

    @Tool(description = "Calcula valor de reembolso para pedidos cancelados")
    public String calculateRefund(@ToolParam(description = "Código do pedido") String orderId) {
        if ("PED-103".equalsIgnoreCase(orderId)) {
            return "Reembolso integral aprovado: R$ 249,90 (estorno em até 2 dias úteis).";
        }
        return "Pedido não elegível para reembolso automático.";
    }
}
