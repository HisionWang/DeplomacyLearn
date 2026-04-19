/***************************************************************************************
  * Copyright (c) 2020-2022 Institute of Computing Technology, Chinese Academy of Sciences
  *
  * XiangShan is licensed under Mulan PSL v2.
  * You can use this software according to the terms and conditions of the Mulan PSL v2.
  * You may obtain a copy of Mulan PSL v2 at:
  *          http://license.coscl.org.cn/MulanPSL2
  *
  * THIS SOFTWARE IS PROVIDED ON AN "AS IS" BASIS, WITHOUT WARRANTIES OF ANY KIND,
  * EITHER EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO NON-INFRINGEMENT,
  * MERCHANTABILITY OR FIT FOR A PARTICULAR PURPOSE.
  *
  * See the Mulan PSL v2 for more details.
  ***************************************************************************************/

package device

import org.chipsalliance.cde.config.Parameters
import chisel3._
import chisel3.experimental.{ExtModule, prefix}
import chisel3.util._
//import difftest.common.DifftestMem
import freechips.rocketchip.amba.axi4.{AXI4MasterNode, AXI4Parameters, AXI4SlaveNode}
import freechips.rocketchip.diplomacy.{AddressSet, InModuleBody, LazyModule, LazyModuleImp}
import utility._
import freechips.rocketchip.diplomacy._
import freechips.rocketchip.amba.axi4._

/**
  * AXI4 Memory Black Box
  * 
  * This is a placeholder for a real memory controller.
  * It has an AXI4 slave interface for memory access.
  */
class AXI4Memory(
  address: Seq[AddressSet],
  size: BigInt = 0x10000000L,
  executable: Boolean = true,
  beatBytes: Int = 8
)(implicit p: Parameters) extends AXI4SlaveModule(address, executable, beatBytes) {
  
  override lazy val module = new AXI4SlaveModuleImp(this) {
    // 不要定义额外的IO，AXI4SlaveModuleImp已经有一个固定接口
    
    // 内部状态寄存器
    val mem_ready = RegInit(true.B)
    val error = RegInit(false.B)
    
    // 简化内存模型
    val memSize = 1024
    val memory = SyncReadMem(memSize, UInt(64.W))
    
    // 地址范围检查
    val addr_valid = in.aw.bits.addr < memSize.U || in.ar.bits.addr < memSize.U
    
    // 设置错误信号
    when(!addr_valid) {
      error := true.B
    }
    
    // 简单处理AR通道
    val ar_fire = in.ar.fire
    when(ar_fire) {
      printf(p"Memory AR: id=${in.ar.bits.id}, addr=0x${Hexadecimal(in.ar.bits.addr)}\n")
    }
    
    // 简单处理R通道 - 返回固定数据用于测试
    in.r.valid := ar_fire
    in.r.bits.data := 0xdeadbeefL.U
    in.r.bits.resp := 0.U
    in.r.bits.last := true.B
    in.r.bits.id := in.ar.bits.id
    in.ar.ready := true.B
    
    // 简单处理AW通道
    val aw_fire = in.aw.fire
    when(aw_fire) {
      printf(p"Memory AW: id=${in.aw.bits.id}, addr=0x${Hexadecimal(in.aw.bits.addr)}\n")
    }
    in.aw.ready := true.B
    
    // 简单处理W通道
    in.w.ready := true.B
    when(in.w.fire) {
      printf(p"Memory W: data=0x${Hexadecimal(in.w.bits.data)}\n")
    }
    
    // 简单处理B通道
    in.b.valid := aw_fire
    in.b.bits.resp := 0.U
    in.b.bits.id := in.aw.bits.id
  }
}